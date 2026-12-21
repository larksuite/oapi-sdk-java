package com.lark.oapi.ws;

import org.junit.Test;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import static org.junit.Assert.*;

public class TestClientClose {
    private void startHeartbeat(Client client) throws Exception {
        java.lang.reflect.Method method = Client.class.getDeclaredMethod("startPingLoop");
        method.setAccessible(true);
        method.invoke(client);
    }

    private Object field(Client client, String name) throws Exception {
        java.lang.reflect.Field field = Client.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(client);
    }

    private void setField(Client client, String name, Object value) throws Exception {
        java.lang.reflect.Field field = Client.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(client, value);
    }

    private CountDownLatch pingLoopOwner(Client client) throws Exception {
        return (CountDownLatch) field(client, "pingLoopOwner");
    }

    /**
     * A client whose connection URL request fails fast, so reconnect() reaches its waits.
     */
    private Client unreachableClient() {
        return new Client.Builder("app_id", "app_secret")
                .autoReconnect(true)
                .domain("http://127.0.0.1:1")
                .build();
    }

    private Thread reconnectInBackground(Client client) {
        Thread thread = new Thread(client::reconnect, "reconnect-under-test");
        thread.setDaemon(true);
        thread.start();
        return thread;
    }

    private static final class RecordingWebSocket implements com.lark.oapi.okhttp.WebSocket {
        volatile int closeCode = -1;

        @Override
        public com.lark.oapi.okhttp.Request request() {
            return null;
        }

        @Override
        public long queueSize() {
            return 0;
        }

        @Override
        public boolean send(String text) {
            return true;
        }

        @Override
        public boolean send(com.lark.oapi.okio.ByteString bytes) {
            return true;
        }

        @Override
        public boolean close(int code, String reason) {
            this.closeCode = code;
            return true;
        }

        @Override
        public void cancel() {
        }
    }

    @Test(timeout = 8000)
    public void closeWakesHeartbeatDuringLongInterval() throws Exception {
        Client client = client();
        try {
            startHeartbeat(client);
            /*-
             * Let the initial two-second delay elapse and enter the 120-second interval.
             */
            Thread.sleep(2200);
            client.close();
            client.executor.shutdown();
            assertTrue("Heartbeat should wake without interrupting the executor",
                    client.executor.awaitTermination(1, TimeUnit.SECONDS));
        } finally {
            client.executor.shutdownNow();
        }
    }

    @Test(timeout = 5000)
    public void restartDoesNotReviveOldHeartbeatOrClearNewSignal() throws Exception {
        Client client = client();
        try {
            startHeartbeat(client);
            CountDownLatch oldSignal = pingLoopOwner(client);
            client.close();
            /*-
             * Exercise heartbeat restart without network access, as start() would.
             */
            client.userClosed = false;
            setField(client, "closeSignal", new CountDownLatch(1));
            startHeartbeat(client);
            CountDownLatch newSignal = pingLoopOwner(client);
            assertNotSame(oldSignal, newSignal);
            assertEquals(0, oldSignal.getCount());
            assertEquals(1, newSignal.getCount());
            startHeartbeat(client);
            assertSame(newSignal, pingLoopOwner(client));
            client.close(true, 1000);
            assertEquals(0, newSignal.getCount());
            assertTrue(client.executor.isTerminated());
        } finally {
            client.executor.shutdownNow();
        }
    }

    @Test(timeout = 5000)
    public void stoppingHeartbeatDoesNotInterruptBusinessTask() throws Exception {
        Client client = client();
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        try {
            Future<Boolean> business = client.executor.submit(() -> {
                started.countDown();
                release.await();
                return true;
            });
            assertTrue(started.await(1, TimeUnit.SECONDS));
            startHeartbeat(client);
            client.close();
            assertFalse(business.isDone());
            release.countDown();
            client.close(true, 1000);
            assertTrue(business.get(1, TimeUnit.SECONDS));
            assertTrue(client.executor.isTerminated());
        } finally {
            release.countDown();
            client.executor.shutdownNow();
        }
    }

    private Client client() {
        return new Client.Builder("app_id", "app_secret").autoReconnect(true).build();
    }

    @Test
    public void defaultClosePreservesExecutorAndStopsReconnect() throws Exception {
        Client client = client();
        try {
            client.close();
            assertTrue(client.userClosed);
            assertFalse(client.shouldReconnect());
            assertFalse(client.executor.isShutdown());
            assertEquals("usable", client.executor.submit(() -> "usable").get(2, TimeUnit.SECONDS));
        } finally {
            client.executor.shutdownNow();
        }
    }

    @Test
    public void falseShutdownPreservesExecutor() {
        Client client = client();
        try {
            client.close(false);
            client.close(false, 0);
            assertTrue(client.userClosed);
            assertFalse(client.executor.isShutdown());
        } finally {
            client.executor.shutdownNow();
        }
    }

    @Test
    public void gracefulShutdownLetsExistingTaskFinish() throws Exception {
        Client client = client();
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        Future<Boolean> task = client.executor.submit(() -> {
            started.countDown();
            release.await();
            return true;
        });
        Thread releaser = new Thread(() -> {
            while (!client.executor.isShutdown()) Thread.yield();
            release.countDown();
        });
        releaser.setDaemon(true);
        try {
            assertTrue(started.await(2, TimeUnit.SECONDS));
            releaser.start();
            client.close(true, 2000);
            assertTrue(task.get(2, TimeUnit.SECONDS));
            assertTrue(client.executor.isTerminated());
        } finally {
            release.countDown();
            client.executor.shutdownNow();
            releaser.join(2000);
        }
    }

    @Test
    public void zeroTimeoutInterruptsUnfinishedTask() throws Exception {
        Client client = client();
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch interrupted = new CountDownLatch(1);
        client.executor.execute(() -> {
            started.countDown();
            try {
                new CountDownLatch(1).await();
            } catch (InterruptedException expected) {
                interrupted.countDown();
            }
        });
        try {
            assertTrue(started.await(2, TimeUnit.SECONDS));
            client.close(true, 0);
            assertTrue(interrupted.await(2, TimeUnit.SECONDS));
            assertTrue(client.executor.awaitTermination(2, TimeUnit.SECONDS));
        } finally {
            client.executor.shutdownNow();
        }
    }

    @Test
    public void interruptionForcesShutdownAndRestoresFlag() throws Exception {
        Client client = client();
        CountDownLatch started = new CountDownLatch(1);
        client.executor.execute(() -> {
            started.countDown();
            try { new CountDownLatch(1).await(); }
            catch (InterruptedException expected) { Thread.currentThread().interrupt(); }
        });
        try {
            assertTrue(started.await(2, TimeUnit.SECONDS));
            Thread.currentThread().interrupt();
            client.close(true, 2000);
            assertTrue(Thread.currentThread().isInterrupted());
            assertTrue(client.executor.isShutdown());
        } finally {
            Thread.interrupted();
            client.executor.shutdownNow();
            assertTrue(client.executor.awaitTermination(2, TimeUnit.SECONDS));
        }
    }

    @Test(timeout = 8000)
    public void closeWakesReconnectInterval() throws Exception {
        Client client = unreachableClient();
        try {
            /*-
             * Skip the jitter and wait on the 120-second interval.
             */
            setField(client, "reconnectNonce", 0);
            Thread reconnect = reconnectInBackground(client);
            Thread.sleep(500);
            assertTrue("Reconnect should be waiting for the next attempt", reconnect.isAlive());
            client.close();
            reconnect.join(2000);
            assertFalse("close() should wake the reconnect wait", reconnect.isAlive());
            assertFalse(client.isReconnecting);
        } finally {
            client.executor.shutdownNow();
        }
    }

    @Test(timeout = 5000)
    public void closeWakesReconnectJitter() throws Exception {
        Client client = unreachableClient();
        try {
            /*-
             * Jitter of up to ten minutes.
             */
            setField(client, "reconnectNonce", 600);
            Thread reconnect = reconnectInBackground(client);
            Thread.sleep(200);
            client.close();
            reconnect.join(2000);
            assertFalse("close() should wake the reconnect jitter", reconnect.isAlive());
        } finally {
            client.executor.shutdownNow();
        }
    }

    @Test(timeout = 8000)
    public void interruptStopsReconnectAndKeepsFlag() throws Exception {
        Client client = unreachableClient();
        AtomicBoolean interrupted = new AtomicBoolean();
        try {
            setField(client, "reconnectNonce", 0);
            Thread reconnect = new Thread(() -> {
                client.reconnect();
                interrupted.set(Thread.currentThread().isInterrupted());
            });
            reconnect.setDaemon(true);
            reconnect.start();
            Thread.sleep(500);
            reconnect.interrupt();
            reconnect.join(2000);
            assertFalse("Interruption should stop reconnecting", reconnect.isAlive());
            assertTrue("Interrupt flag should be restored", interrupted.get());
        } finally {
            client.close();
            client.executor.shutdownNow();
        }
    }

    @Test
    public void handshakeCompletingAfterCloseIsClosed() {
        Client client = client();
        try {
            client.close();
            RecordingWebSocket late = new RecordingWebSocket();
            new Listener(client).onOpen(late, null);
            assertEquals(1000, late.closeCode);
            assertNull(client.conn);
        } finally {
            client.executor.shutdownNow();
        }
    }

    @Test
    public void handshakeBeforeCloseIsAdoptedAndClosedByClose() {
        Client client = client();
        try {
            RecordingWebSocket open = new RecordingWebSocket();
            assertTrue(client.attach(open));
            assertSame(open, client.conn);
            client.close();
            assertEquals(1000, open.closeCode);
            assertNull(client.conn);
        } finally {
            client.executor.shutdownNow();
        }
    }

    @Test
    public void messageAfterShutdownIsDropped() {
        Client client = client();
        client.close(true, 0);
        new Listener(client).onMessage(new RecordingWebSocket(), com.lark.oapi.okio.ByteString.EMPTY);
    }

    @Test
    public void shutdownIsRepeatableAndPreventsRestart() {
        Client client = client();
        try {
            client.close(true);
            client.close(true);
            assertTrue(client.executor.isTerminated());
            try {
                client.start();
                fail("Restart after executor shutdown must fail before network access");
            } catch (IllegalStateException expected) {
                assertTrue(client.userClosed);
            }
        } finally {
            client.executor.shutdownNow();
        }
    }

    @Test
    public void negativeTimeoutDoesNotCloseClient() {
        Client client = client();
        try {
            try {
                client.close(true, -1);
                fail("Negative timeout must be rejected");
            } catch (IllegalArgumentException expected) {
                assertFalse(client.userClosed);
                assertFalse(client.executor.isShutdown());
            }
        } finally {
            client.executor.shutdownNow();
        }
    }
}
