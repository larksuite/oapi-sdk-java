package com.lark.oapi.ws;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import com.lark.oapi.google.protobuf.ByteString;
import com.lark.oapi.core.Constants;
import com.lark.oapi.core.UserAgent;
import com.lark.oapi.core.auth.ClientAssertionProvider;
import com.lark.oapi.core.auth.ClientAssertionToken;
import com.lark.oapi.core.auth.ClientAssertionUtils;
import com.lark.oapi.core.auth.TargetInfo;
import com.lark.oapi.core.enums.BaseUrlEnum;
import com.lark.oapi.core.utils.Jsons;
import com.lark.oapi.core.utils.Strings;
import com.lark.oapi.event.EventDispatcher;
import com.lark.oapi.event.exception.HandlerNotFoundException;
import com.lark.oapi.okhttp.*;
import com.lark.oapi.ws.enums.FrameType;
import com.lark.oapi.ws.enums.MessageType;
import com.lark.oapi.ws.exception.ClientException;
import com.lark.oapi.ws.exception.HeaderNotFoundException;
import com.lark.oapi.ws.exception.ServerException;
import com.lark.oapi.ws.exception.ServerUnreachableException;
import com.lark.oapi.ws.model.BootstrapRequest;
import com.lark.oapi.ws.model.ClientConfig;
import com.lark.oapi.ws.model.Endpoint;
import com.lark.oapi.ws.model.EndpointResp;
import com.lark.oapi.ws.pb.Pbbp2;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.TimeUnit;

import static com.lark.oapi.ws.Constant.*;

public class Client {
    private static final Logger log = LoggerFactory.getLogger(Client.class);
    private static final long DEFAULT_SHUTDOWN_TIMEOUT_MILLIS = 30000;

    protected final ExecutorService executor = Executors.newFixedThreadPool(Runtime.getRuntime().availableProcessors() * 2 + 1);
    private final String appId;
    private final String appSecret;
    private final EventDispatcher eventHandler;
    private final String domain;
    private final String userAgent;
    private final Map<String, String> headers;
    private final ClientAssertionProvider clientAssertionProvider;
    private final TenantAccessTokenProvider tenantAccessTokenProvider;
    private final OkHttpClient httpClient;
    private final ConnectionConfig connectionConfig;
    private final Cache<String, byte[][]> cache;
    private final Runnable onReconnecting;
    private final Runnable onReconnected;
    protected Boolean autoReconnect;
    protected WebSocket conn;
    protected String connUrl;
    protected volatile Boolean isReconnecting;
    protected volatile boolean userClosed;
    private String serviceId;
    private String connId;
    private Integer reconnectNonce;
    private Integer reconnectCount;
    private Integer reconnectInterval;
    private Integer pingInterval;
    private volatile CompletableFuture<Void> readyFuture;
    /**
     * Released by close(); heartbeat and reconnect waits of the current run watch it,
     * and a later start() gets a fresh one, so restarting cannot revive an old wait.
     */
    private CountDownLatch closeSignal;
    /**
     * The close signal of the run that owns the active heartbeat loop; null when no loop
     * is running. Only compared by identity, never counted down.
     */
    private CountDownLatch pingLoopOwner;
    private volatile boolean hasEverConnected;


    private Client(Builder builder) {
        this.connectionConfig = new ConnectionConfig(builder.connectionHost, builder.connectionHeaders);
        this.appId = builder.appId;
        this.appSecret = builder.appSecret;
        this.eventHandler = builder.eventHandler;
        this.autoReconnect = builder.autoReconnect != null ? builder.autoReconnect : true;
        this.domain = builder.domain != null ? builder.domain : BaseUrlEnum.FeiShu.getUrl();
        this.userAgent = UserAgent.build(builder.source);
        this.clientAssertionProvider = builder.clientAssertionProvider;
        this.tenantAccessTokenProvider = builder.tenantAccessTokenProvider;
        this.headers = new HashMap<>();
        if (builder.headers != null) {
            this.headers.putAll(builder.headers);
        }
        this.reconnectNonce = 30;
        this.reconnectCount = -1;
        this.reconnectInterval = 120;
        this.pingInterval = 120;
        this.httpClient = builder.httpClient != null ? builder.httpClient : new OkHttpClient();
        this.isReconnecting = false;
        this.userClosed = false;
        this.cache = CacheBuilder.newBuilder().expireAfterWrite(5, TimeUnit.MINUTES).build();
        this.readyFuture = new CompletableFuture<>();
        this.closeSignal = new CountDownLatch(1);
        this.onReconnecting = builder.onReconnecting;
        this.onReconnected = builder.onReconnected;
        this.hasEverConnected = false;
    }

    public void start() {
        if (this.executor.isShutdown()) {
            throw new IllegalStateException("websocket client executor has been shutdown");
        }
        synchronized (this) {
            this.userClosed = false;
            if (this.closeSignal.getCount() == 0) {
                this.closeSignal = new CountDownLatch(1);
            }
        }
        if (this.readyFuture.isDone()) {
            this.readyFuture = new CompletableFuture<>();
        }
        try {
            this.connect();
        } catch (ClientException e) {
            markFailed(e);
            log.error(e.toString());
            throw e;
        } catch (Throwable t) {
            log.error(t.toString());
            this.disconnect();
            if (shouldReconnect()) {
                try {
                    this.reconnect();
                } catch (Throwable reconnectError) {
                    markFailed(reconnectError);
                    if (reconnectError instanceof RuntimeException) {
                        throw (RuntimeException) reconnectError;
                    }
                    if (reconnectError instanceof Error) {
                        throw (Error) reconnectError;
                    }
                    throw new RuntimeException(reconnectError);
                }
            } else {
                markFailed(t);
            }
        }
        startPingLoop();
    }

    public void awaitReady(long timeoutMs) throws Exception {
        try {
            this.readyFuture.get(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            throw new ServerUnreachableException(String.format("websocket handshake did not complete within %dms", timeoutMs));
        } catch (java.util.concurrent.ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof Exception) {
                throw (Exception) cause;
            }
            throw new RuntimeException(cause);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw e;
        }
    }

    /**
     * Disconnects without shutting down the executor, preserving the existing restart behavior.
     */
    public void close() {
        this.userClosed = true;
        synchronized (this) {
            this.closeSignal.countDown();
        }
        if (!this.readyFuture.isDone()) {
            this.readyFuture.completeExceptionally(new ServerUnreachableException("websocket client closed"));
        }
        this.disconnect();
    }

    /**
     * Disconnects and optionally shuts down the executor, waiting up to 30 seconds
     * before interrupting unfinished tasks. A shut-down client cannot be restarted.
     * Call with {@code shutdown=true} from outside this client's event/worker threads.
     *
     * @param shutdown whether to permanently shut down the executor
     */
    public void close(boolean shutdown) {
        close(shutdown, DEFAULT_SHUTDOWN_TIMEOUT_MILLIS);
    }

    /**
     * Disconnects and optionally shuts down the executor gracefully. If the wait expires,
     * unfinished tasks are interrupted; their termination is not guaranteed on return.
     * Interruption of the caller triggers immediate shutdown and restores its interrupt flag.
     * A shut-down client cannot be restarted. To avoid waiting for the calling task itself,
     * call with {@code shutdown=true} from outside this client's event/worker threads.
     *
     * @param shutdown whether to permanently shut down the executor; false preserves it
     * @param timeoutMillis non-negative graceful shutdown wait in milliseconds; ignored
     *                      when shutdown is false; zero requests immediate forced shutdown
     * @throws IllegalArgumentException if timeoutMillis is negative
     */
    public void close(boolean shutdown, long timeoutMillis) {
        if (shutdown && timeoutMillis < 0) {
            throw new IllegalArgumentException("timeoutMillis must not be negative");
        }
        try {
            close();
        } finally {
            if (shutdown) {
                this.executor.shutdown();
                try {
                    if (!this.executor.awaitTermination(timeoutMillis, TimeUnit.MILLISECONDS)) {
                        this.executor.shutdownNow();
                    }
                } catch (InterruptedException e) {
                    this.executor.shutdownNow();
                    Thread.currentThread().interrupt();
                }
            }
        }
    }

    private synchronized void startPingLoop() {
        CountDownLatch run = this.closeSignal;
        if (this.userClosed || run.getCount() == 0 || this.pingLoopOwner == run) {
            return;
        }
        this.pingLoopOwner = run;
        try {
            this.executor.execute(() -> pingLoop(run));
        } catch (RuntimeException e) {
            this.pingLoopOwner = null;
            throw e;
        }
    }

    private void pingLoop(CountDownLatch run) {
        try {
            if (awaitClose(run, 2000)) {
                return;
            }
            do {
                try {
                    if (this.conn != null) {
                        Pbbp2.Frame frame = newPingFrame(Integer.parseInt(this.serviceId));
                        this.conn.send(com.lark.oapi.okio.ByteString.of(frame.toByteArray()));
                        log.debug(fmtLog("ping success"));
                    }
                } catch (Throwable t) {
                    log.warn(fmtLog("ping failed"), t);
                }
            } while (!awaitClose(run, this.pingInterval * 1000L));
        } finally {
            synchronized (this) {
                if (this.pingLoopOwner == run) {
                    this.pingLoopOwner = null;
                }
            }
        }
    }

    /**
     * Adopts a newly opened connection. A handshake that completes after close() is closed
     * at once instead of leaving a live connection behind.
     *
     * @return false if the client has been closed and the connection was rejected
     */
    protected synchronized boolean attach(WebSocket webSocket) {
        if (this.userClosed) {
            webSocket.close(1000, "client closed");
            return false;
        }
        this.conn = webSocket;
        return true;
    }

    protected synchronized void disconnect() {
        try {
            if (this.conn == null) {
                return;
            }
            this.conn.close(1000, "client closed");
            log.info(fmtLog("disconnected to %s", this.connUrl));
        } finally {
            this.conn = null;
            this.connUrl = null;
            this.connId = null;
            this.serviceId = null;
        }
    }

    protected void reconnect() {
        CountDownLatch run;
        synchronized (this) {
            run = this.closeSignal;
        }
        this.isReconnecting = true;

        try {
            if (this.hasEverConnected) {
                safeRun(this.onReconnecting);
            }
            log.info("start reconnecting...");
            // 首次重连随机抖动
            if (this.reconnectNonce > 0) {
                Random rand = new Random();
                int nonce = rand.nextInt(this.reconnectNonce * 1000);
                if (awaitClose(run, nonce)) {
                    return;
                }
            }
            if (!shouldReconnect()) {
                return;
            }

            // 重连
            if (this.reconnectCount >= 0) {
                for (int i = 0; i < this.reconnectCount && shouldReconnect(); i++) {
                    if (this.conn != null) {
                        return;
                    }
                    if (tryConnect(i)) {
                        return;
                    }
                    if (awaitClose(run, this.reconnectInterval * 1000L)) {
                        return;
                    }
                }
                if (!shouldReconnect()) {
                    return;
                }
                throw new ServerUnreachableException(String.format("unable to connect to the server after trying %d times", this.reconnectCount));
            } else {
                int i = 0;
                while (shouldReconnect()) {
                    if (this.conn != null) {
                        return;
                    }
                    if (tryConnect(i)) {
                        return;
                    }
                    if (awaitClose(run, this.reconnectInterval * 1000L)) {
                        return;
                    }
                    i++;
                }
            }
        } finally {
            this.isReconnecting = false;
        }
    }

    private boolean tryConnect(int cnt) {
        if (!shouldReconnect()) {
            return false;
        }
        cnt++;
        String time;
        switch (cnt) {
            case 1:
                time = cnt + "st";
                break;
            case 2:
                time = cnt + "nd";
                break;
            case 3:
                time = cnt + "rd";
                break;
            default:
                time = cnt + "th";
                break;
        }

        log.info(fmtLog("trying to reconnect for the %s time", time));
        try {
            connect();
            return true;
        } catch (ClientException e) {
            log.error(e.toString());
            throw e;
        } catch (Throwable t) {
            log.error(t.toString());
            return false;
        }
    }

    protected void markConnected() {
        if (this.userClosed) {
            return;
        }
        if (this.readyFuture.isCompletedExceptionally()) {
            this.readyFuture = new CompletableFuture<>();
        }
        if (Boolean.TRUE.equals(this.isReconnecting) && this.hasEverConnected) {
            safeRun(this.onReconnected);
        }
        this.hasEverConnected = true;
        if (!this.readyFuture.isDone()) {
            this.readyFuture.complete(null);
        }
    }

    protected void markFailed(Throwable error) {
        if (!this.readyFuture.isDone()) {
            this.readyFuture.completeExceptionally(error);
        }
    }

    protected boolean shouldReconnect() {
        return this.autoReconnect && !this.userClosed;
    }

    private String getConnUrl() throws Exception {
        BootstrapPreparedRequest preparedRequest = prepareBootstrapRequest();
        String body = Jsons.DEFAULT.toJson(preparedRequest.body);
        Request.Builder requestBuilder = new Request.Builder()
                .url(preparedRequest.reqUrl);
        applyHeaders(requestBuilder);
        if (Strings.isNotEmpty(preparedRequest.targetServiceHeader)) {
            requestBuilder.header(Constants.HEADER_X_TARGET_SERVICE, preparedRequest.targetServiceHeader);
        }
        if (Strings.isNotEmpty(preparedRequest.authorization)) {
            requestBuilder.header("Authorization", preparedRequest.authorization);
        }
        Request request = requestBuilder
                .header("locale", "zh")
                .header("User-Agent", resolvedUserAgent())
                .post(RequestBody.create(MediaType.parse("application/json; charset=utf-8"), body))
                .build();
        try (Response response = this.httpClient.newCall(request).execute()) {
            String responseBody = response.body() == null ? "" : response.body().string();
            if (response.code() != 200 || response.body() == null) {
                throw new ServerException(response.code(), bestEndpointMessage(responseBody, "system busy"));
            }

            EndpointResp resp = Jsons.DEFAULT.fromJson(responseBody, EndpointResp.class);
            if (resp.getCode() == SYSTEM_BUSY) {
                throw new ServerException(resp.getCode(), "system busy");
            } else if (resp.getCode() == INTERNAL_ERROR) {
                throw new ServerException(resp.getCode(), resp.getMsg());
            } else if (resp.getCode() != OK) {
                throw new ClientException(resp.getCode(), resp.getMsg());
            }

            Endpoint data = resp.getData();
            if (data.getClientConfig() != null) {
                this.configure(data.getClientConfig());
            }

            return data.getUrl();
        }
    }

    private BootstrapPreparedRequest prepareBootstrapRequest() throws Exception {
        BootstrapRequest body = new BootstrapRequest();
        if (this.tenantAccessTokenProvider != null) {
            String token;
            try {
                token = this.tenantAccessTokenProvider.retrieveToken();
            } catch (Exception e) {
                throw new ClientException(400, "failed to retrieve tenant access token", e);
            }
            if (Strings.isEmpty(token)) {
                throw new ClientException(400, "tenant access token is empty");
            }
            return new BootstrapPreparedRequest(body, this.domain + GEN_ENDPOINT_BY_TENANT_ACCESS_TOKEN_URI,
                    "", "Bearer " + token);
        }

        body.setAppId(this.appId);
        body.setAppSecret("");
        body.setClientAssertion("");
        String reqUrl = this.domain + GEN_ENDPOINT_URI;
        String targetServiceHeader = "";

        if (this.clientAssertionProvider == null) {
            if (Strings.isEmpty(this.appSecret)) {
                throw new ClientException(Constants.ERR_CODE_APP_SECRET_AND_CLIENT_ASSERTION_EMPTY,
                        "appSecret and clientAssertionProvider cannot both be empty");
            }
            body.setAppSecret(this.appSecret);
            return new BootstrapPreparedRequest(body, reqUrl, targetServiceHeader, "");
        }

        String aud = ClientAssertionUtils.extractAudFromUrl(this.domain);
        ClientAssertionToken token;
        try {
            token = this.clientAssertionProvider.retrieveToken(aud);
        } catch (Exception e) {
            throw new ClientException(Constants.ERR_CODE_CLIENT_ASSERTION_RETRIEVE_FAILED, e.getMessage(), e);
        }
        if (token == null || Strings.isEmpty(token.getValue())) {
            throw new ClientException(Constants.ERR_CODE_CLIENT_ASSERTION_TOKEN_EMPTY,
                    "client assertion token is empty");
        }
        body.setClientAssertion(token.getValue());
        TargetInfo targetInfo = token.getTargetInfo();
        if (targetInfo != null && Strings.isNotEmpty(targetInfo.getTargetService())) {
            reqUrl = ClientAssertionUtils.buildProxyUrl(
                    targetInfo.getTargetService(),
                    targetInfo.getTargetPrefix(),
                    GEN_ENDPOINT_URI);
            targetServiceHeader = aud;
        }
        return new BootstrapPreparedRequest(body, reqUrl, targetServiceHeader, "");
    }

    private String bestEndpointMessage(String responseBody, String fallback) {
        if (Strings.isEmpty(responseBody)) {
            return fallback;
        }
        try {
            EndpointResp resp = Jsons.DEFAULT.fromJson(responseBody, EndpointResp.class);
            if (resp != null && Strings.isNotEmpty(resp.getMsg())) {
                return resp.getMsg();
            }
        } catch (Throwable ignored) {
        }
        return fallback;
    }

    private synchronized void connect() throws Exception {
        if (this.conn != null) {
            return;
        }
        this.connUrl = this.connectionConfig.connectionUrl(this.getConnUrl());
        HttpUrl u = parseUrl(this.connUrl);
        this.connId = u.queryParameter(DEVICE_ID);
        this.serviceId = u.queryParameter(SERVICE_ID);

        Request request = this.connectionConfig.handshakeRequest(connUrl, resolvedUserAgent());
        this.httpClient.newWebSocket(request, new Listener(this));
    }

    protected void handleMessage(byte[] msg) {
        try {
            Pbbp2.Frame frame = Pbbp2.Frame.parseFrom(msg);
            FrameType ft = FrameType.of(frame.getMethod());

            switch (ft) {
                case CONTROL:
                    handleControlFrame(frame);
                    break;
                case DATA:
                    handleDataFrame(frame);
                    break;
            }
        } catch (Exception e) {
            log.error(fmtLog("handle message failed"), e);
        }
    }

    private void handleControlFrame(Pbbp2.Frame frame) {
        List<Pbbp2.Header> hs = frame.getHeadersList();
        MessageType mt = MessageType.of(getString(hs, HEADER_TYPE));

        switch (mt) {
            case PING:
                return;
            case PONG:
                log.debug(fmtLog("receive pong"));
                if (!frame.hasPayload()) {
                    return;
                }
                ClientConfig conf = Jsons.DEFAULT.fromJson(frame.getPayload().toStringUtf8(), ClientConfig.class);
                configure(conf);
                break;
        }
    }

    private void handleDataFrame(Pbbp2.Frame frame) {
        List<Pbbp2.Header> hs = frame.getHeadersList();
        String msgId = getString(hs, HEADER_MESSAGE_ID);
        String traceId = getString(hs, HEADER_TRACE_ID);
        Integer sum = getInteger(hs, HEADER_SUM);
        Integer seq = getInteger(hs, HEADER_SEQ);
        String type = getString(hs, HEADER_TYPE);

        byte[] pl = frame.getPayload().toByteArray();
        if (sum > 1) {
            // 合包
            pl = combine(msgId, sum, seq, pl);
            if (pl == null) {
                return;
            }
        }

        MessageType mt = MessageType.of(type);
        log.debug(fmtLog("receive message, message_type: %s, message_id: %s, trace_id: %s, payload: %s",
                mt.getName(), msgId, traceId, new String(pl, StandardCharsets.UTF_8)));

        com.lark.oapi.ws.model.Response response = new com.lark.oapi.ws.model.Response(200);
        long start = System.currentTimeMillis();
        try {
            switch (mt) {
                case EVENT:
                    Object r = this.eventHandler.doWithoutValidation(pl);
                    if (r != null) {
                        response.setData(Jsons.DEFAULT.toJson(r).getBytes(StandardCharsets.UTF_8));
                    }
                    break;
                case CARD:
                    return;
            }
        } catch (Throwable e) {
            if (e instanceof HandlerNotFoundException) {
                log.warn(fmtLog("handle message failed, message_type: %s, message_id: %s, trace_id: %s, err: %s",
                        mt.getName(), msgId, traceId, e.getMessage()));
            } else {
                log.error(fmtLog("handle message failed, message_type: %s, message_id: %s, trace_id: %s,",
                        mt.getName(), msgId, traceId), e);
            }
            response = new com.lark.oapi.ws.model.Response(500);
        }
        long end = System.currentTimeMillis();

        byte[] resp = Jsons.DEFAULT.toJson(response).getBytes(StandardCharsets.UTF_8);
        byte[] bs = frame.toBuilder()
                .setPayload(ByteString.copyFrom(resp))
                .addHeaders(Pbbp2.Header.newBuilder()
                        .setKey(HEADER_BIZ_RT)
                        .setValue(String.valueOf(end - start))
                        .build())
                .build()
                .toByteArray();
        this.conn.send(com.lark.oapi.okio.ByteString.of(bs));
    }

    private byte[] combine(String msgId, int sum, int seq, byte[] bs) {
        byte[][] val = this.cache.getIfPresent(msgId);
        if (val == null) {
            byte[][] buf = new byte[sum][];
            buf[seq] = bs;
            this.cache.put(msgId, buf);
            return null;
        }

        val[seq] = bs;
        ByteArrayOutputStream pl = new ByteArrayOutputStream();
        for (byte[] v : val) {
            if (v == null) {
                this.cache.put(msgId, val);
                return null;
            }
            try {
                pl.write(v);
            } catch (IOException ignored) {
            }
        }

        return pl.toByteArray();
    }

    private void configure(ClientConfig conf) {
        this.reconnectCount = conf.getReconnectCount();
        this.reconnectInterval = conf.getReconnectInterval();
        this.reconnectNonce = conf.getReconnectNonce();
        this.pingInterval = conf.getPingInterval();
    }

    private HttpUrl parseUrl(String url) {
        String httpUrl = url.replace("wss://", "https://").replace("ws://", "https://");
        HttpUrl u = HttpUrl.parse(httpUrl);
        if (u == null) {
            throw new ServerException(500, "connect url is invalid");
        }
        return u;
    }

    private String getString(List<Pbbp2.Header> headers, String key) {
        return headers.stream()
                .filter(o -> o.getKey().equals(key))
                .findFirst()
                .map(Pbbp2.Header::getValue)
                .orElseThrow(() -> new HeaderNotFoundException(key));
    }

    private Integer getInteger(List<Pbbp2.Header> headers, String key) {
        return headers.stream()
                .filter(o -> o.getKey().equals(key))
                .findFirst()
                .map(Pbbp2.Header::getValue)
                .map(Integer::parseInt)
                .orElseThrow(() -> new HeaderNotFoundException(key));
    }

    protected String fmtLog(String format, Object... args) {
        String log = String.format(format, args);

        if (this.connId != null) {
            log += String.format(" [conn_id=%s]", this.connId);
        }

        return log;
    }

    private Pbbp2.Frame newPingFrame(int serviceId) {
        return Pbbp2.Frame.newBuilder()
                .setService(serviceId)
                .setMethod(FrameType.CONTROL.getCode())
                .addHeaders(Pbbp2.Header.newBuilder()
                        .setKey(HEADER_TYPE)
                        .setValue(MessageType.PING.getName())
                        .build())
                .setSeqID(0)
                .setLogID(0)
                .build();
    }

    /**
     * Waits unless the run is closed first. Interruption also ends the wait, with the
     * interrupt flag restored, so shutdownNow() can stop a waiting thread.
     *
     * @return true if the caller should stop: the run was closed or the thread was interrupted
     */
    private boolean awaitClose(CountDownLatch run, long millis) {
        try {
            return run.await(millis, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return true;
        }
    }

    private void safeRun(Runnable callback) {
        if (callback == null) {
            return;
        }
        try {
            callback.run();
        } catch (Throwable ignored) {
        }
    }

    private void applyHeaders(Request.Builder requestBuilder) {
        for (Map.Entry<String, String> header : this.headers.entrySet()) {
            if (header.getKey() != null && header.getValue() != null) {
                requestBuilder.addHeader(header.getKey(), header.getValue());
            }
        }
    }

    private String resolvedUserAgent() {
        for (Map.Entry<String, String> header : this.headers.entrySet()) {
            if (header.getKey() != null
                    && header.getValue() != null
                    && "User-Agent".equalsIgnoreCase(header.getKey())) {
                return header.getValue();
            }
        }
        return this.userAgent;
    }

    public static class Builder {
        private final String appId;
        private final String appSecret;
        private EventDispatcher eventHandler;
        private Boolean autoReconnect;
        private String domain;
        private Map<String, String> headers;
        private String source;
        private Runnable onReconnecting;
        private Runnable onReconnected;
        private ClientAssertionProvider clientAssertionProvider;
        private TenantAccessTokenProvider tenantAccessTokenProvider;
        private OkHttpClient httpClient;
        private String connectionHost;
        private Map<String, String> connectionHeaders;

        public Builder(String appId, String appSecret) {
            this.appId = appId;
            this.appSecret = appSecret;
        }

        public Builder eventHandler(EventDispatcher eventHandler) {
            this.eventHandler = eventHandler;
            return this;
        }

        public Builder autoReconnect(Boolean autoReconnect) {
            this.autoReconnect = autoReconnect;
            return this;
        }

        public Builder domain(String domain) {
            this.domain = domain;
            return this;
        }

        public Builder headers(Map<String, String> headers) {
            this.headers = headers;
            return this;
        }

        public Builder header(String key, String value) {
            if (this.headers == null) {
                this.headers = new HashMap<>();
            }
            this.headers.put(key, value);
            return this;
        }

        public Builder clientAssertionProvider(ClientAssertionProvider provider) {
            this.clientAssertionProvider = provider;
            return this;
        }

        /**
         * Fetch a tenant access token for each connection attempt, including reconnects.
         * AppID is required. AppSecret is ignored. Cannot be combined with clientAssertionProvider.
         */
        public Builder tenantAccessTokenProvider(TenantAccessTokenProvider provider) {
            this.tenantAccessTokenProvider = provider;
            return this;
        }

        public Builder httpClient(OkHttpClient httpClient) {
            this.httpClient = httpClient;
            return this;
        }

        /**
         * Override only the WebSocket URL host[:port], preserving its path/query.
         * TLS uses the resulting host and the existing httpClient configuration.
         * Invalid configuration is rejected by build().
         */
        public Builder connectionHost(String host) {
            this.connectionHost = host;
            return this;
        }

        /**
         * Set WebSocket handshake headers, also used on reconnect. build() copies
         * the map; protocol-owned headers are rejected. Bootstrap is unaffected.
         */
        public Builder connectionHeaders(Map<String, String> headers) {
            this.connectionHeaders = headers;
            return this;
        }

        public Builder source(String source) {
            this.source = source;
            return this;
        }

        public Builder onReconnecting(Runnable onReconnecting) {
            this.onReconnecting = onReconnecting;
            return this;
        }

        public Builder onReconnected(Runnable onReconnected) {
            this.onReconnected = onReconnected;
            return this;
        }

        public Client build() {
            if (tenantAccessTokenProvider != null) {
                if (Strings.isEmpty(appId)) {
                    throw new IllegalArgumentException("appId is required");
                }
                if (clientAssertionProvider != null) {
                    throw new IllegalArgumentException("tenantAccessTokenProvider and clientAssertionProvider cannot be combined");
                }
            }
            return new Client(this);
        }
    }

    private static class BootstrapPreparedRequest {
        private final BootstrapRequest body;
        private final String reqUrl;
        private final String targetServiceHeader;
        private final String authorization;

        private BootstrapPreparedRequest(BootstrapRequest body, String reqUrl, String targetServiceHeader,
                                         String authorization) {
            this.body = body;
            this.reqUrl = reqUrl;
            this.targetServiceHeader = targetServiceHeader;
            this.authorization = authorization;
        }
    }
}
