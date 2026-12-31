[**README of Larksuite(Overseas)**](README.md) | 飞书

Agent v1 完整调用示例（对话、SSE、文件上传、续读与打断）：[接入指南](./sample/agent/README.md)。

# 飞书开放接口SDK

## 概述

---

- 飞书开放平台，便于企业应用与飞书集成，让协同与管理更加高效，[概述](https://open.feishu.cn/document/uQjL04CN/ucDOz4yN4MjL3gzM)

- 飞书开发接口SDK，便捷调用服务端API与订阅服务端事件，例如：消息&群组、通讯录、日历、视频会议、云文档、
  OKR等具体可以访问 [飞书开放平台文档](https://open.feishu.cn/document/) 看看【服务端 API】。

## 问题反馈

--- 

- 如有任何SDK使用相关问题，请提交 [Github Issues](https://github.com/larksuite/oapi-sdk-java/issues), 我们会在收到
  Issues 的第一时间处理，并尽快给您答复。

## 运行环境

---

- JDK 1.8及以上

## 安装方法

---

- 如果增加的 larksuite-oapi 依赖，无法发现获取，请在 pom.xml 的 \<project\> 里增加 \<repositories\>

```xml

<project>
  <repositories>
    <repository>
      <id>Central Repository</id>
      <url>https://repo1.maven.org/maven2/</url>
    </repository>
  </repositories>
  <dependencies>
    ...
  </dependencies>
</project>
```

- 最新的发布候选版本，提供更多[开放服务 API](/larksuite-oapi/src/main/java/com/larksuite/oapi/service) 以及 Bug 修复

```shell
<dependency>
    <groupId>com.larksuite.oapi</groupId>
    <artifactId>larksuite-oapi</artifactId>
    <version>1.0.18-rc7</version>
</dependency>
```

## 术语解释

- 飞书（FeiShu）：Lark在中国的称呼，主要为国内的企业提供服务，拥有独立的[域名地址](https://www.feishu.cn)。
- 开发文档：开放平台的开放接口的参考，**开发者必看，可以使用搜索功能，高效的查询文档**。[更多介绍说明](https://open.feishu.cn/document/) 。
- 开发者后台：开发者开发应用的管理后台，[更多介绍说明](https://open.feishu.cn/app/) 。
- 企业自建应用：应用仅仅可在本企业内安装使用，[更多介绍说明](https://open.feishu.cn/document/uQjL04CN/ukzM04SOzQjL5MDN) 。
- 应用商店应用：应用会在 [应用目录](https://app.feishu.cn/?lang=zh-CN)
  展示，各个企业可以选择安装，[更多介绍说明](https://open.feishu.cn/document/uQjL04CN/ugTO5UjL4kTO14CO5kTN) 。

![App type](doc/app_type.zh.png)

## 快速使用

---

### 调用服务端API

- **
  必看** [如何调用服务端API](https://open.feishu.cn/document/ukTMukTMukTM/uYTM5UjL2ETO14iNxkTN/guide-to-use-server-api)
  ，了解调用服务端API的过程及注意事项。
    -
  由于SDK已经封装了app_access_token、tenant_access_token的获取，所以在调业务API的时候，不需要去获取app_access_token、tenant_access_token。如果业务接口需要使用user_access_token，需要进行设置（Request.setUserAccessToken("
  UserAccessToken")），具体请看 README.zh.md -> 如何构建请求（Request）
- 更多使用示例，请看[ApiSample.java](sample/src/main/java/com/larksuite/oapi/sample/api/ApiSample.java)

### Channel 与 Agent 接入

SDK 提供 `LarkChannel` 高层会话通道，适用于 AI Agent、机器人、客服助手、知识库问答等会话场景。它把 WebSocket/Webhook 事件接入、消息归一化、安全策略、回复发送、流式输出、资源上传下载、卡片动作和表情反应封装到统一的 Java 入口中。

如果只是偶尔调用开放接口，直接使用 `Client` 即可；如果需要长期监听消息、理解上下文并回写结果，建议使用 Channel 承担连接、归一化、去重、策略拦截和发送细节。

核心入口：

- 使用 `LarkChannelFactory.createLarkChannel(...)` 创建通道。
- 调用 `connect()` 后再处理入站事件；返回值是 `CompletableFuture<BotIdentity>`，可直接读取机器人身份。
- 使用 `channel.on("message", handler)`、`channel.on("cardAction", handler)`、`channel.on("reject", handler)` 等事件监听会话。
- 使用 `send(...)` 回复消息，使用 `stream(...)` 输出流式结果，使用 `downloadResource(...)` 读取图片和文件内容。
- 使用 `policy(...)` 配置群聊白名单、单聊模式、是否必须 @ 机器人、是否响应 @ 所有人等安全策略。
- 只有确实需要原始事件字段时再开启 `includeRawEvent(true)`。

- 使用指南：[Java Channel 使用指南](CHANNEL.md)
- 可运行示例：[ChannelSample.java](sample/src/main/java/com/lark/oapi/sample/channel/ChannelSample.java)

### 一键创建应用

SDK 提供 `RegisterApp.register(...)` 能力，基于 OAuth 2.0 Device Authorization Grant（RFC 8628）协议实现一键创建应用。
该方法会返回一个验证链接，用户在飞书/Lark 中打开该链接完成授权后，即可自动注册应用并获取凭据，无需手动到开发者后台创建。

```java
import com.lark.oapi.scene.registration.AppPreset;
import com.lark.oapi.scene.registration.RegisterApp;
import com.lark.oapi.scene.registration.RegisterAppException;
import com.lark.oapi.scene.registration.RegisterAppOptions;
import com.lark.oapi.scene.registration.RegisterAppResult;

public class Sample {

    public static void main(String[] args) {
        try {
            RegisterAppResult result = RegisterApp.register(
                    RegisterAppOptions.newBuilder()
                            .source("test")
                            .appPreset(AppPreset.newBuilder()
                                    .avatars(
                                            "https://s1-imfile.feishucdn.com/static-resource/v1/v3_00cj_d6bebede-c56b-40a2-b767-8e9da07f3b3g",
                                            "https://s1-imfile.feishucdn.com/static-resource/v1/v2_bc5d2075-fcbd-41f8-bfe3-5a5ecbf0f7dg"
                                    )
                                    .name("{user}的应用")
                                    .desc("由业务平台自动生成")
                                    .build())
                            .onQRCode(info -> {
                                System.out.println("Please scan the QR code:");
                                System.out.println(info.getUrl());
                                System.out.println(String.format("Link expires in %s seconds", info.getExpireIn()));
                            })
                            .onStatusChange(info -> System.out.println(
                                    "status: " + info.getStatus()
                                            + (info.getInterval() > 0
                                            ? String.format(" (Interval: %s seconds)", info.getInterval())
                                            : "")
                            ))
                            .build()
            );

            System.out.println("App ID: " + result.getClientId());
            System.out.println("App Secret: " + result.getClientSecret());
            System.out.println("User Info: " + result.getUserInfo());
        } catch (RegisterAppException e) {
            System.err.println("fail: " + e.getCode() + " " + e.getDescription());
        }
    }
}
```

真实可运行示例：
- [RegisterAppRealDemo](larksuite-oapi/src/test/java/com/lark/oapi/scene/registration/RegisterAppRealDemo.java)
- [RegisterAppAppPresetE2E](sample/src/main/java/com/lark/oapi/sample/scene/registration/RegisterAppAppPresetE2E.java)

#### 自定义权限/事件/回调与更新已有应用

创建应用时，可以通过 `addons` 在平台基础模板上增量申请权限、事件订阅和回调。这些配置会预填到用户打开验证链接后的确认页中，用户确认后生效：

```java
import com.lark.oapi.scene.registration.AppAddons;

// 创建：增量申请权限/事件/回调，且只允许创建新应用。
RegisterApp.register(RegisterAppOptions.newBuilder()
        .addons(AppAddons.newBuilder()
                .tenantScopes("im:message:send_as_bot")
                .userScopes("calendar:calendar:read")
                .tenantEvents("im.message.receive_v1")
                .callbacks("card.action.trigger")
                .build())
        .createOnly(true)
        .onQRCode(info -> System.out.println(info.getUrl()))
        .build());

// 更新：传入已有应用的 appId，让用户确认增量配置变更。
RegisterApp.register(RegisterAppOptions.newBuilder()
        .appId("cli_xxx")
        .addons(AppAddons.newBuilder()
                .tenantScopes("drive:drive.metadata:readonly")
                .build())
        .onQRCode(info -> System.out.println(info.getUrl()))
        .build());

// 最小底座：preset(false) 把底座切换为最小基础模板，确认页只展示 addons 中显式声明的配置。
// 此时增量项可以为空。
RegisterApp.register(RegisterAppOptions.newBuilder()
        .addons(AppAddons.newBuilder()
                .preset(false)
                .tenantScopes("im:message:send_as_bot")
                .build())
        .onQRCode(info -> System.out.println(info.getUrl()))
        .build());
```

注意：

- `addons` 仅支持增量叠加，不能删减基础模板里的权限。
- `addons.preset` 控制底座模板：缺省或 `true` 保留平台默认模板（含默认权限/事件/回调）；`false` 切换为最小基础模板（仅机器人能力，无业务权限），最终配置完全由 `addons` 声明。`preset(false)` 时增量项可以全部为空。
- 仅支持 5 类公开配置：应用/用户身份权限、应用/用户身份事件、回调。事件请求 URL、`security.*`、加密 key 等敏感配置不能通过 `addons` 传入，需要使用[更新应用开发配置 OpenAPI](https://open.feishu.cn/document/uAjLw4CM/ukTMukTMukTM/application-v7/application-v7/application-config/patch)。
- SDK 校验数据形状和非空值，不校验权限点/事件/回调名称是否存在于平台目录。

#### `RegisterAppOptions` 参数

| 参数 | 描述 | 类型 | 必须 | 默认 |
| ---- | ---- | ---- | ---- | ---- |
| `source` | 来源标识，拼入二维码 URL 的 `source` 参数，格式为 `java-sdk/{source}` | `String` | 否 | - |
| `domain` | 自定义飞书认证基地址 | `String` | 否 | `https://accounts.feishu.cn` |
| `larkDomain` | 自定义 Lark 认证基地址，检测到 Lark 租户时自动切换 | `String` | 否 | `https://accounts.larksuite.com` |
| `appPreset` | 预设应用信息，用于初始化应用创建页。所有字段都是可选的，用户扫码后仍可在页面手动修改。SDK 会自动对原始值做 URL Encode。 | `AppPreset` | 否 | - |
| `appPreset.avatar` | 应用头像候选 URL，支持 1-6 个；传多个时默认选中第一个。图片格式、GIF 截帧、裁切和展示由页面/服务端处理。 | `String` / `String[]` / `List<String>` | 否 | - |
| `appPreset.name` | 应用名称，支持 `{user}` 占位符，由应用创建页替换为扫码用户名称。 | `String` | 否 | - |
| `appPreset.desc` | 应用描述，支持 `{user}` 占位符。 | `String` | 否 | - |
| `addons` | 增量权限/事件/回调配置，预填到确认页。 | `AppAddons` | 否 | - |
| `addons.preset` | 底座模板开关。缺省或 `true` 保留平台默认模板；`false` 切换为最小基础模板，确认页只展示 `addons` 中显式声明的配置。 | `boolean` | 否 | 平台默认模板 |
| `addons.scopes.tenant` | 应用身份权限列表，例如 `im:message:send_as_bot`。 | `String[]` / `List<String>` | 否 | - |
| `addons.scopes.user` | 用户身份权限列表，例如 `calendar:calendar:read`。 | `String[]` / `List<String>` | 否 | - |
| `addons.events.items.tenant` | 应用身份事件列表，例如 `im.message.receive_v1`。 | `String[]` / `List<String>` | 否 | - |
| `addons.events.items.user` | 用户身份事件列表，例如 `calendar.calendar.event.changed_v4`。 | `String[]` / `List<String>` | 否 | - |
| `addons.callbacks.items` | 回调列表，例如 `card.action.trigger`。 | `String[]` / `List<String>` | 否 | - |
| `createOnly` | 为 `true` 时落地页仅允许创建新应用，并隐藏选择已有应用入口。 | `boolean` | 否 | `false` |
| `appId` | 已有应用的 App ID（`cli_` 前缀）。传入后流程会让用户确认 `addons` 带来的配置 diff。`createOnly` 为 `true` 时页面会忽略该参数。 | `String` | 否 | - |
| `onQRCode` | 验证链接就绪时的回调，参数为 `QRCodeInfo`，包含 `url` 和 `expireIn` | `Consumer<QRCodeInfo>` | 是 | - |
| `onStatusChange` | 轮询状态变化时的回调，参数为 `StatusChangeInfo` | `Consumer<StatusChangeInfo>` | 否 | - |

#### 返回值

| 字段 | 类型 | 描述 |
| ---- | ---- | ---- |
| `clientId` | `String` | App ID |
| `clientSecret` | `String` | App Secret |
| `userInfo` | `UserInfo` | 扫码用户信息 |
| `userInfo.openId` | `String` | 用户的 `open_id` |
| `userInfo.tenantBrand` | `String` | `"feishu"` 或 `"lark"` |

#### 状态回调

| 状态 | 描述 |
| ---- | ---- |
| `polling` | 仍在等待用户授权 |
| `slow_down` | 服务端要求降低轮询频率，`interval` 为新的轮询间隔（秒） |
| `domain_switched` | SDK 检测到 Lark 租户并切换到 `larkDomain` 继续轮询 |

#### 错误处理

`RegisterAppException` 包含 `code` 和 `description` 字段：

| code | 描述 |
| ---- | ---- |
| `access_denied` | 用户拒绝了授权 |
| `expired_token` | 二维码过期或轮询超时 |
| `abort` | 通过线程中断取消了注册流程 |
| `invalid_response` | 服务端返回了不符合预期的响应 |

#### 使用`企业自建应用`访问 发送文本消息API 示例

- 有些老版接口，没有直接可以使用的SDK，可以使用`原生`模式。

```java
package com.larksuite.oapi.sample.api;

import com.larksuite.oapi.core.AppSettings;
import com.larksuite.oapi.core.Config;
import com.larksuite.oapi.core.cache.LocalCache;
import com.larksuite.oapi.core.enums.BaseUrlEnum;
import com.larksuite.oapi.core.token.AccessTokenType;
import com.larksuite.oapi.core.api.Api;
import com.larksuite.oapi.core.api.request.Request;
import com.larksuite.oapi.core.response.BaseResponse;
import com.larksuite.oapi.core.utils.Jsons;

import java.util.HashMap;
import java.util.Map;

public class Sample {

  // 企业自建应用的配置
  // AppID、AppSecret: "开发者后台" -> "凭证与基础信息" -> 应用凭证（App ID、App Secret）
  // VerificationToken、EncryptKey："开发者后台" -> "事件订阅" -> 事件订阅（Verification Token、Encrypt Key）。
  public static final AppSettings appSettings = Config.createInternalAppSettings("AppID",
      "AppSecret", "VerificationToken", "EncryptKey");

  // 当前访问的是飞书，使用默认存储，更多可选配置，请看：README.zh.md->高级使用->如何构建整体配置（Config）。
  public static final Config config = new Config(Domain.FeiShu, appSettings, new DefaultStore());

  public static void main(String[] args) throws Exception {
    // 发送消息的内容
    Map<String, Object> message = new HashMap<>();
    message.put("user_id", "77bbc392");
    message.put("msg_type", "text");
    Map<String, Object> content = new HashMap<>();
    content.put("text", "java test");
    message.put("content", content);

    // 构建请求
    Request<Map<String, Object>, Map<String, Object>> request = Request.newRequest(
        "message/v4/send",
        "POST", AccessTokenType.Tenant, message, new HashMap<>());

    // 发送请求，拿到结果 = http response body json
    Response<Map<String, Object>> response = Api.send(config, request);
    // 打印请求的RequestID
    System.out.println(response.getRequestID());
    // 打印请求的响应状态吗
    System.out.println(response.getHTTPStatusCode());
    // 打印请求的结果
    System.out.println(Jsons.DEFAULT_GSON.toJson(response));
  }
}
```

#### 使用`企业自建应用`访问 修改用户部分信息API 示例

- 该接口是新的接口（请看"README.zh.md -> 已生成SDK的业务服务"），可以直接使用SDK。

```java
package com.larksuite.oapi.sample.api;

import com.larksuite.oapi.core.AppSettings;
import com.larksuite.oapi.core.Config;
import com.larksuite.oapi.core.cache.LocalCache;
import com.larksuite.oapi.core.enums.BaseUrlEnum;
import com.larksuite.oapi.core.response.BaseResponse;
import com.larksuite.oapi.core.utils.Jsons;
import com.larksuite.oapi.service.contact.v3.ContactService;
import com.larksuite.oapi.service.contact.v3.model.User;
import com.larksuite.oapi.service.contact.v3.model.UserPatchResult;

public class ContactSample {

  // 企业自建应用的配置
  // AppID、AppSecret: "开发者后台" -> "凭证与基础信息" -> 应用凭证（App ID、App Secret）
  // VerificationToken、EncryptKey："开发者后台" -> "事件订阅" -> 事件订阅（Verification Token、Encrypt Key）。
  public static final AppSettings appSettings = Config.createInternalAppSettings("AppID",
      "AppSecret", "VerificationToken", "EncryptKey");

  // 当前访问的是飞书，使用默认存储，更多可选配置，请看：README.zh.md->高级使用->如何构建整体配置（Config）。
  public static final Config config = new Config(Domain.FeiShu, appSettings, new DefaultStore());

  public static void main(String[] args) throws Exception {
    ContactService contactService = new ContactService(config);
    // 用户要更新的信息
    User user = new User();
    user.setName("rename");
    // 封装请求 & 执行请求 & 返回请求结果
    Response<UserPatchResult> response = contactService.getUsers().patch(user)
        .setUserId("77bbc392").setUserIdType("user_id").execute();
    // 打印请求的RequestID
    System.out.println(response.getRequestID());
    // 打印请求的响应状态吗
    System.out.println(response.getHTTPStatusCode());
    // 打印请求的结果
    System.out.println(Jsons.DEFAULT_GSON.toJson(response));
  }
}

```

#### [使用`应用商店应用`调用 服务端API 示例](doc/ISV.APP.README.zh.md)

### 订阅服务端事件

- **必看** [订阅事件概述](https://open.feishu.cn/document/ukTMukTMukTM/uUTNz4SN1MjL1UzM) ，了解订阅事件的过程及注意事项。
-

更多使用示例，请看[EventController.java](spring-boot-examples/src/main/java/com/larksuite/oapi/example/EventController.java)
（含：结合spring-boot的使用）

#### 使用`企业自建应用` 订阅 [首次启用应用事件](https://open.feishu.cn/document/ukTMukTMukTM/uQTNxYjL0UTM24CN1EjN) 示例

- 有些老的事件，没有直接可以使用的SDK，可以使用`原生`模式

```java
package com.larksuite.oapi.example;

import com.larksuite.oapi.core.Config;
import com.larksuite.oapi.core.Context;
import com.larksuite.oapi.core.event.DefaultHandler;
import com.larksuite.oapi.core.event.Event;
import com.larksuite.oapi.core.event.EventServlet;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.annotation.PostConstruct;
import javax.servlet.annotation.WebServlet;
import java.util.Map;

// "开发者后台" -> "事件订阅" ，设置请求网址 URL：https://domain/webhook/event
// 继承EventServlet
@WebServlet("/webhook/event")
public class EventController extends EventServlet {

  private static final Logger log = LoggerFactory.getLogger(EventController.class);

  // 通过InitConfig.java提供Config实例，依赖注入Config实例
  public EventController(Config config) {
    super(config);
  }

  @PostConstruct
  public void init() {
    // 设置首次启用应用事件处理者
    Event.setTypeHandler(this.getConfig(), "app_open", new DefaultHandler() {
      @Override
      public void Handle(Context context, Map<String, Object> event) throws Exception {
        // 打印请求的Request ID
        log.info("requestId:{}", context.getRequestID());
        // 打印事件
        log.info("event:{}", event);
      }
    });
  }
}
```

#### 使用`企业自建应用`订阅 [用户数据变更事件](https://open.feishu.cn/document/ukTMukTMukTM/uITNxYjLyUTM24iM1EjN#70402aa) 示例

- 该接口是新的事件（请看"README.zh.md -> 已生成SDK的业务服务"），可以直接使用SDK

```java
package com.larksuite.oapi.example;

import com.larksuite.oapi.core.Config;
import com.larksuite.oapi.core.Context;
import com.larksuite.oapi.core.event.EventServlet;
import com.larksuite.oapi.core.utils.Jsons;
import com.larksuite.oapi.service.contact.v3.ContactService;
import com.larksuite.oapi.service.contact.v3.model.UserUpdatedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.annotation.PostConstruct;
import javax.servlet.annotation.WebServlet;

// "开发者后台" -> "事件订阅" 请求网址 URL：https://domain/webhook/event
// 继承EventServlet
@WebServlet("/webhook/event")
public class EventController extends EventServlet {

  private static final Logger log = LoggerFactory.getLogger(EventController.class);

  // 通过InitConfig.java提供Config实例，依赖注入Config实例
  public EventController(Config config) {
    super(config);
  }

  @PostConstruct
  public void init() {
    ContactService contactService = new ContactService(this.getConfig());
    // 设置用户数据变更事件处理者
    contactService.setUserUpdatedEventHandler(new ContactService.UserUpdatedEventHandler() {
      @Override
      public void Handle(Context context, UserUpdatedEvent event) throws Exception {
        // 打印请求的Request ID
        log.info("requestId:{}", context.getRequestID());
        // 打印事件
        log.info("event:{}", event);
      }
    });
  }
}

```

### 处理消息卡片回调

- **必看** [消息卡片开发流程](https://open.feishu.cn/document/ukTMukTMukTM/uAzMxEjLwMTMx4CMzETM)
  ，了解订阅事件的过程及注意事项
-

更多使用示例，请看：请看[CardController.java](spring-boot-examples/src/main/java/com/larksuite/oapi/example/CardController.java)
（含：结合spring-boot的使用）

#### 使用`企业自建应用`处理消息卡片回调示例

```java
package com.larksuite.oapi.example;

import com.larksuite.oapi.core.Config;
import com.larksuite.oapi.core.Context;
import com.larksuite.oapi.core.card.Card;
import com.larksuite.oapi.core.card.CardServlet;
import com.larksuite.oapi.core.card.IHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.annotation.PostConstruct;
import javax.servlet.annotation.WebServlet;

// 设置 "开发者后台" -> "应用功能" -> "机器人" 消息卡片请求网址：https://domain/webhook/card
// 继承CardServlet
@WebServlet("/webhook/card")
public class CardController extends CardServlet {

  private static final Logger log = LoggerFactory.getLogger(CardController.class);

  // 通过InitConfig.java提供Config实例，依赖注入Config实例
  public CardController(Config config) {
    super(config);
  }

  @PostConstruct
  public void init() {
    // 设置消息卡片的处理者
    Card.setHandler(this.getConfig(), new IHandler() {

      // 返回值：可以为null、新的消息卡片的Json字符串
      @Override
      public Object handle(Context context, com.larksuite.oapi.core.card.mode.Card card)
          throws Exception {
        // 打印消息卡片
        log.info("card:{}", card);
        log.info("card.getAction:{}", card.getAction());
        return "{\"config\":{\"wide_screen_mode\":true},\"i18n_elements\":{\"zh_cn\":[{\"tag\":\"div\",\"text\":{\"tag\":\"lark_md\",\"content\":\"[飞书](https://www.feishu.cn)整合即时沟通、日历、音视频会议、云文档、云盘、工作台等功能于一体，成就组织和个人，更高效、更愉悦。\"}}]}}";
      }
    });
  }
}

```    

## 高级使用

---

### 如何构建应用配置（AppSettings）

```java
package com.larksuite.oapi.sample.api;

import com.larksuite.oapi.core.AppSettings;
import com.larksuite.oapi.core.Config;

public class Sample {

  // 防止应用信息泄漏，配置环境变量中，变量（4个）说明：
  // APP_ID："开发者后台" -> "凭证与基础信息" -> 应用凭证 App ID
  // APP_SECRET："开发者后台" -> "凭证与基础信息" -> 应用凭证 App Secret
  // VERIFICATION_TOKEN："开发者后台" -> "事件订阅" -> 事件订阅 Verification Token
  // ENCRYPT_KEY："开发者后台" -> "事件订阅" -> 事件订阅 Encrypt Key
  // 企业自建应用的配置，通过环境变量获取应用配置
  AppSettings appSettings = Config.getInternalAppSettingsByEnv();
  // 应用商店应用的配置，通过环境变量获取应用配置
  AppSettings appSettings = Config.getIsvAppSettingsByEnv();

  // 参数说明：
  // AppID、AppSecret: "开发者后台" -> "凭证与基础信息" -> 应用凭证（App ID、App Secret）
  // VerificationToken、EncryptKey："开发者后台" -> "事件订阅" -> 事件订阅（Verification Token、Encrypt Key）
  // 企业自建应用的配置
  AppSettings appSettings = Config.createInternalAppSettings("AppID", "AppSecret",
      "VerificationToken", "EncryptKey");
  // 应用商店应用的配置
  AppSettings appSettings = Config.createIsvAppSettings("AppID", "AppSecret", "VerificationToken",
      "EncryptKey");
}

```

### 如何构建整体配置（Config）

- 访问 飞书、LarkSuite或者其他
- 应用的配置
- 存储接口（Store）的实现，用于保存访问凭证（app/tenant_access_token）、临时凭证(app_ticket）
  -
  推荐使用Redis实现，请看示例代码：[RedisStore.java](sample/src/main/java/com/larksuite/oapi/sample/config/RedisStore.java)
    - 减少获取 访问凭证 的次数，防止调用访问凭证 接口被限频。 -
      应用商品应用，接受开放平台下发的app_ticket，会保存到存储中，所以存储接口（Store）的实现的实现需要支持分布式存储。

```java
package com.larksuite.oapi.sample.api;

import com.larksuite.oapi.core.AppSettings;
import com.larksuite.oapi.core.Config;
import com.larksuite.oapi.core.enums.BaseUrlEnum;
import com.larksuite.oapi.core.cache.ICache;

public class Sample {

  AppSettings appSettings = Config.getIsvAppSettingsByEnv();

  // 方法一，推荐使用Redis实现存储接口（Store），减少访问获取AccessToken接口的次数
  // 参数说明：
  // domain：URL域名枚举，值范围：Domain.FeiShu / Domain.LarkSuite
  // appSettings：应用配置
  // store: [存储接口](larksuite-oapi/src/main/java/com/larksuite/oapi/core)，用来存储 app_ticket/access_token
  Config config = new Config(Domain domain, AppSettings appSettings, IStore store);


  // 方法二，推荐使用Redis实现存储接口（Store），减少访问获取AccessToken接口的次数
  // 参数说明：
  // domain：URL域名地址，例如："https://open.feishu.cn"
  // appSettings：应用配置
  // store: [存储接口](larksuite-oapi/src/main/java/com/larksuite/oapi/core)，用来存储 app_ticket/access_token
  Config config = new Config(String domain, AppSettings appSettings, IStore store);
}
```

### 如何构建请求（Request）

- 有些老版接口，没有直接可以使用的SDK，可以使用原生模式，这时需要构建请求。
- 更多示例，请看：[ApiSample.java](sample/src/main/java/com/larksuite/oapi/sample/api/ApiSample.java)
  （含：文件的上传与下载）

```java
package com.larksuite.oapi.sample.api;

import com.larksuite.oapi.core.token.AccessTokenType;
import com.larksuite.oapi.core.api.request.Request;
import com.larksuite.oapi.core.api.request.RequestOptFn;

public class Sample {

  // 参数说明：
  // httpPath：API路径（`open-apis/`之后的路径），例如：https://domain/open-apis/contact/v3/users/:user_id，则 httpPath："contact/v3/users/:user_id"
  // httpMethod: GET/POST/PUT/BATCH/DELETE
  // accessTokenType：API使用哪种访问凭证枚举，取值范围：AccessTokenType.App/AccessTokenType.Tenant/AccessTokenType.User，例如：AccessTokenType.Tenant
  // input：请求体（可能是 new FormData()（文件上传））,如果不需要请求体（例如一些GET请求），则传：null
  // output：响应体（output := response["data"])
  // requestOptFns：扩展函数，一些不常用的参数封装，如下：
  // Request.setPathParams(map[string]object{"user_id": 4})：设置URL Path参数（有:前缀）值，当httpPath="contact/v3/users/:user_id"时，请求的URL="https://{domain}/open-apis/contact/v3/users/4"
  // Request.setQueryParams(map[string]object{"age":4,"types":[1,2]})：设置 URL query，会在url追加?age=4&types=1&types=2
  // Request.setResponseStream()，设置响应的是否是流，例如下载文件，这时：output的类型需要实现 java.io.OutputStream 接口
  // Request.setNotDataField()，有一些 API 的响应体没有`data`字段，需要设置 
  // Request.setTenantKey("TenantKey")，以`应用商店应用`身份，表示使用`tenant_access_token`访问API，需要设置
  // Request.setUserAccessToken("UserAccessToken")，表示使用`user_access_token`访问API，需要设置
  // Request.setTimeout(int time, TimeUnit timeUnit)，设置请求超时的时间
  Request<I, O> req = Request.newRequest(String httpPath, String httpMethod, AccessTokenType
      accessTokenType,
      I input, O output, RequestOptFn...requestOptFns)
}
```

### Context的常用方法

```java
package com.larksuite.oapi.sample.api;

import com.larksuite.oapi.core.Config;
import com.larksuite.oapi.core.Context;

public class Sample {

  // 在事件订阅与消息卡片回调的处理者中，可以从core.Context中获取 Config
  Config config = Config.ByCtx(Context context);
}

```

### 如何发送请求

- 更多示例，请看：[ApiSample.java](sample/src/main/java/com/larksuite/oapi/sample/api/ApiSample.java)
  （含：文件的上传与下载）
-

由于SDK已经封装了app_access_token、tenant_access_token的获取，所以在调业务API的时候，不需要去获取app_access_token、tenant_access_token。如果业务接口需要使用user_access_token，需要进行设置（Request.setUserAccessToken("
UserAccessToken")），具体请看 README.zh.md -> 如何构建请求（Request）

```java
package com.larksuite.oapi.sample.api;

import com.larksuite.oapi.core.Config;
import com.larksuite.oapi.core.api.Api;
import com.larksuite.oapi.core.response.BaseResponse;

public class Sample {

  // 参数说明：
  // req：请求（Request）
  // 返回值说明：
  // Response<O>：请求的结果（= http response body）
  // Exception：发送请求出现的异常
  Response<O> response = Api.send(Config config, Request < I, O > request) throws Exception;
}
```

### 下载文件工具

- 通过网络请求下载文件
-

更多使用示例，请看：[sample/tools/FileDownloadSample.java](sample/src/main/java/com/larksuite/oapi/sample/tools/FileDownloadSample.java)

```java
import com.larksuite.oapi.core.utils.Files;

/**
 * @param url File net url
 * @return InputStream must close!!!!
 * @throws IOException IO exception
 */
public static InputStream DownloadFileToStream(String url)throws IOException{}

/**
 * @param url File net url
 * @return File bytes
 * @throws IOException IO exception
 */
public static byte[]DownloadFile(String url)throws IOException{
    }

```

## 已生成SDK的业务服务

---

|业务域|版本|路径|代码示例|
|---|---|---|----|
|[用户身份验证](https://open.feishu.cn/document/ukTMukTMukTM/uETOwYjLxkDM24SM5AjN)|v1|[service/authen](larksuite-oapi/src/main/java/com/larksuite/oapi/service/authen)|[sample/api/AuthenSample.java](sample/src/main/java/com/larksuite/oapi/sample/api/AuthenSample.java)|
|[通讯录](https://open.feishu.cn/document/ukTMukTMukTM/uETNz4SM1MjLxUzM/v3/introduction)|v3|[service/contact](larksuite-oapi/src/main/java/com/larksuite/oapi/service/contact)|[sample/api/ContactSample.java](sample/src/main/java/com/larksuite/oapi/sample/api/ContactSample.java)|
|[日历](https://open.feishu.cn/document/ukTMukTMukTM/uETM3YjLxEzN24SMxcjN)|v4|[service/calendar](larksuite-oapi/src/main/java/com/larksuite/oapi/service/calendar)|[sample/api/CalendarSample.java](sample/src/main/java/com/larksuite/oapi/sample/api/CalendarSample.java)|
|[消息与群组](https://open.feishu.cn/document/uAjLw4CM/ukTMukTMukTM/reference/im-v1/message/create)|v1|[service/im](larksuite-oapi/src/main/java/com/larksuite/oapi/service/im)||

## License

---

- Apache-2.0

## 联系我们

---

- 飞书：[服务端SDK](https://open.feishu.cn/document/ukTMukTMukTM/uETO1YjLxkTN24SM5UjN)
  页面右上角【这篇文档是否对你有帮助？】提交反馈

## Webhook 来源校验

未配置 EncryptKey 且显式配置非空 VerificationToken 时，SDK 会在分发普通事件和回调前严格校验 token：v1 使用顶层 `token`，v2 使用 `header.token`；缺失、null、空字符串、非字符串或不匹配均拒绝。显式配置 VerificationToken 后，challenge 请求同样必须通过校验。

两个凭证都为空时保留原有行为。加密事件继续使用现有解密和签名校验；长连接继续通过内部可信分发路径处理。

回滚：撤销本次修复会恢复已配置 VerificationToken 却未严格校验的缺口；回滚前应确保 Webhook 入口已有独立来源校验。

### 运行中更新 Webhook 凭证

可以在事件分发器 Builder 上注册 Provider，通过更新本地缓存的不可变快照轮换凭证：

```java
AtomicReference<WebhookCredentials> current = new AtomicReference<>(
    new WebhookCredentials("initial-encrypt-key", "initial-verification-token"));
EventDispatcher dispatcher = EventDispatcher.newBuilder("", "")
    .webhookCredentialsProvider(current::get)
    // 在此注册事件处理器。
    .build();
// 配置刷新成功后：
current.set(new WebhookCredentials("new-encrypt-key", "new-verification-token"));
```

导入 `java.util.concurrent.atomic.AtomicReference`、
`com.lark.oapi.event.WebhookCredentials` 和 `com.lark.oapi.event.EventDispatcher`。
`WebhookCredentials` 构造参数顺序是 EncryptKey、VerificationToken。
初始化只注册 Provider，每次 HTTP Webhook（含 challenge、卡片回调）在解析和解密前
调用一次，整个请求使用同一个不可变快照；长连接可信分发不调用 Provider。
公开的 `parseReq`、`decryptEvent` 辅助方法和凭证 getter 仍使用静态配置，
需要动态凭证的 HTTP 请求请使用 `handle`。

Provider 必须线程安全且及时返回，建议只读取本地缓存；外部 I/O 的超时由 Provider
负责。SDK 不增加后台线程或重试。异常、null 返回值或 null 字段会拒绝请求，
不回退静态凭证，也不暴露 Provider 异常详情。成功返回两个空字符串时，保留静态
空字符串配置的行为，包括原有 challenge 校验。未配置 Provider 时保持已有行为。
回滚时移除 Provider 注册并配置静态凭证即可，不需要回退此前的 token 校验修复。

## 使用租户访问令牌建立 WebSocket 长连接

如果应用已有获取 `tenant_access_token` 的方式，可以使用 `com.lark.oapi.ws.Client` 的 `tenantAccessTokenProvider`。AppID 必填，AppSecret 可传空字符串。请将示例中的 `getCurrentTenantAccessToken()` 替换为自己的取票方法，返回不带 `Bearer ` 前缀的令牌。

```java
Client client = new Client.Builder(System.getenv("APP_ID"), "")
    .tenantAccessTokenProvider(() -> getCurrentTenantAccessToken())
    .eventHandler(eventHandler)
    .build();
client.start();
```

首次建连和每次重连时，SDK 都会调用 `retrieveToken()`，仅在请求 `POST /callback/ws/v2/endpoint` 时通过 `Authorization: Bearer <token>` 传递令牌，请求体为 `{}`。该模式忽略 AppSecret，不能同时配置 `clientAssertionProvider`。

## WebSocket 连接 Host 与握手 Header

`domain` 用于 HTTP 获取连接地址。新增的连接 Host 只改写 WebSocket URL 的 `host[:port]`，保留协议、路径和查询参数；默认 DNS、TLS/SNI 跟随最终域名，已有自定义传输配置仍然生效。以下域名仅为占位示例。

```java
Client client = new Client.Builder(System.getenv("APP_ID"), System.getenv("APP_SECRET"))
    .domain("https://bootstrap.example.com")
    .connectionHost("websocket.example.com:443")
    .connectionHeaders(Collections.singletonMap("X-Route", "events"))
    .eventHandler(eventHandler)
    .build();
```

握手 Header 在初始化时复制，每次连接再使用独立副本，首次连接和重连均生效，不发送到 HTTP 获取连接地址的请求。未配置时保留原行为。Host、Connection、Upgrade、Sec-WebSocket-* 不允许通过 Header 覆盖。Host 只检查空值、协议/路径和查询参数；其他地址及 Header 配置直接传入底层库，不增加 SDK 格式校验。上述基础 Host 和保留 Header 检查在网络调用前执行（Go 在 Start 返回错误，其他语言在构造或 build 时抛错）。只使用开发者可信配置，不直接透传终端请求中的 Host/Header。

## WebSocket 客户端关闭与资源释放

底层 `com.lark.oapi.ws.Client` 提供三种关闭方式：

```java
client.close();              // 只断开连接，保留线程池和现有重新启动行为
client.close(true);          // 永久关闭，默认最多等待 30 秒让现有任务结束
client.close(true, 5000L);   // 永久关闭，最多等待 5000 毫秒
```

`close(false)` 和 `close(false, timeoutMillis)` 与 `close()` 一样保留线程池。
等待时长单位为毫秒，必须非负；0 表示不等待，未结束的任务会立即收到中断。
永久关闭先调用 `shutdown()`，等待超时后调用 `shutdownNow()`；返回时不保证不响应中断的任务已经退出。
调用线程被中断时会强制关闭线程池并恢复中断标记。
线程池销毁后不能再次 `start()`，需要创建新的 Client。
请在 SDK 事件处理/工作线程之外调用带线程池销毁的重载，避免等待当前任务自身退出。
应用最终退出或丢弃客户端时应使用 `close(true)`；保留无参关闭行为以兼容现有代码。

关闭客户端时会立即唤醒并停止心跳和正在等待的重连，不中断业务任务；关闭后才完成的握手会被立即关闭。每次重启使用独立的停止信号，避免旧的心跳或重连循环恢复运行。
