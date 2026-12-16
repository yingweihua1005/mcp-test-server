# MCP 测试 Server

本服务提供订单、工单、天气地理和连通性验证等 **10 个工具**，同时支持 Streamable HTTP 与 SSE。

> **数据全部虚构**：订单、收货人、手机号、地址、工单内容均为演示数据，手机号已掩码、地址只到区级，不含任何真实个人信息。

## 快速开始

### 1. 环境要求

- JDK 21，Spring Boot 3.5.16
- Maven 3.8+
- MySQL 8.x（本机即可）

### 2. 创建订单库

```sql
CREATE DATABASE `order-service` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
```

首次启动时 Flyway 会自动建表并导入 **100 条虚构订单、15 个商品及对应物流轨迹**。

### 3. 启动

```sh
export ORDER_DB_PASSWORD='<MySQL 密码>'
JAVA_HOME=/opt/homebrew/opt/openjdk@21 mvn -s maven-settings.xml spring-boot:run
```

服务默认监听 `127.0.0.1:8081`：

- Streamable HTTP：`http://127.0.0.1:8081/mcp`
- SSE：`http://127.0.0.1:8081/sse`（消息端点 `/message`）

### 4. （可选）初始化工单演示数据

**只有要演示 `get_ticket` / `list_tickets` 时才需要**。工单表属于客服售后域资产，本服务只读、不建表、不迁移，因此在干净环境里该表不存在，这两个工具会返回「工单数据未初始化」提示。

```sh
mysql -h 127.0.0.1 -P 3306 -u root -p < demo-setup/cs_ticket_demo.sql
```

脚本幂等（`IF NOT EXISTS` / `INSERT IGNORE`），可重复执行，会为 3 个演示账号各建 3 张工单。

## 工具清单

| 工具 | 说明 | 需要 callerToken | 依赖 |
|---|---|---|---|
| `get_order` | 按订单号查询订单详情（商品、金额、收货信息、物流轨迹） | 是 | MySQL |
| `list_orders` | 查询当前用户名下订单列表（无需订单号） | 是 | MySQL |
| `get_ticket` | 按工单号查询工单详情 | 是 | MySQL + 工单数据 |
| `list_tickets` | 查询当前用户名下工单列表（无需工单号） | 是 | MySQL + 工单数据 |
| `find_place` | 查询城市名称、经纬度、国家、行政区 | 否 | 外网 |
| `get_weather_forecast` | 查询城市未来 7 天真实天气预报 | 否 | 外网 |
| `get_terrain_elevation` | 查询城市所在地地形海拔（米） | 否 | 外网 |
| `get_air_quality` | 查询城市当前 AQI、PM2.5、PM10 | 否 | 外网 |
| `sum_amounts` | 两数求和（最小连通性验证用） | 否 | 无 |
| `echo_ping` | 原样返回输入文本，用于验证工具发现与调用 | 否 | 无 |

后 4 个天气地理工具走 [open-meteo](https://open-meteo.com/) 公共接口，**需要能访问外网**；无外网环境下会返回上游查询失败。金额字段以分为单位。

## 身份校验：callerToken

带「需要 callerToken」标记的 4 个业务工具都要求调用方携带身份令牌：

```
callerToken = userId : HMAC-SHA256(userId, secret)
```

**设计意图**：订单与工单按登录用户做归属过滤，且身份必须由**调用方服务端注入**，不允许模型自行填写 —— 否则模型（或被注入提示词的攻击者）可以伪造任意 userId 读取他人订单。`callerToken` 缺失或签名不匹配时，工具一律拒绝执行，且不区分「缺令牌」与「坏令牌」，避免泄露服务端信息。

> 这是 V3/V4 迁移修复的越权读取漏洞（IDOR）：早期订单表没有客户归属字段，`get_order` 只按订单号查询且订单号顺序编号，任意调用方可枚举查询任何人的收货人、地址、金额与物流。

### 签发演示令牌

```sh
# 打印全部演示账号令牌
CALLER_SECRET='dev-shared-secret-change-me' \
  java -cp target/test-classes:target/classes com.example.mcptest.security.DevTokenPrinter

# 只签发指定 userId
CALLER_SECRET='dev-shared-secret-change-me' \
  java -cp target/test-classes:target/classes com.example.mcptest.security.DevTokenPrinter 6
```

> 先执行 `mvn -s maven-settings.xml test-compile`。`DevTokenPrinter` 位于测试目录，仅用于本地演示，不进入服务 JAR。

### 密钥环境变量对应关系

本服务与各调用方工程读取的变量名不同，**但值必须完全一致**，否则签名对不上、令牌被拒：

| 角色 | 环境变量 | 默认值 |
|---|---|---|
| 本服务（MCP server） | `CALLER_SECRET` | `dev-shared-secret-change-me` |
| 调用方（变体 A） | `AICS_MCP_CALLER_SECRET` | `dev-shared-secret-change-me` |
| 调用方（变体 B） | `CS_MCP_CALLER_SECRET` | `dev-shared-secret-change-me` |

`DevTokenPrinter` 会按 `CALLER_SECRET` → `AICS_MCP_CALLER_SECRET` → `CS_MCP_CALLER_SECRET` 顺序读取，命中哪个都能签发。

## 演示账号与可查数据

订单与工单都按 `user_id` 做归属过滤，**跨账号查询会被拒绝**（与「不存在」返回同样结果，不泄露存在性）。演示时请用对应账号的令牌：

| userId | 账号 | 可查订单 | 可查工单（需先初始化工单数据） |
|---|---|---|---|
| 2 | `test-user`（张先生 / 李女士 / 赵先生） | `A100`（已签收）、`B739`（运输中）等 | `TKT-20261116-0007` 起 |
| 6 | `cs_demo`（陈女士） | `ORD-202611-0014` | `TKT-20261110-0001` 起 |
| 7 | `wsf_demo2`（王先生，越权对照账号） | `C846`（已签收） | `TKT-20261113-0004` 起 |

想演示越权防护：用 userId=6 的令牌查 `C846`（属于 userId=7），会得到「订单不存在或不属于当前用户」。

## 环境变量

| 变量 | 默认值 | 说明 |
|---|---|---|
| `ORDER_DB_URL` | `jdbc:mysql://127.0.0.1:3306/order-service?...` | 订单库连接串 |
| `ORDER_DB_USER` | `root` | 订单库用户名 |
| `ORDER_DB_PASSWORD` | `root` | 订单库密码 |
| `CALLER_SECRET` | `dev-shared-secret-change-me` | 调用方令牌签名密钥 |
| `CS_DB_URL` | `jdbc:mysql://127.0.0.1:3306/customer_service?...` | 工单库连接串（只读） |
| `CS_DB_USER` | `cs_app` | 工单库用户名 |
| `CS_DB_PASSWORD` | `cs_app_pwd` | 工单库密码 |
| `ORDER_MCP_BIND_ADDRESS` | `127.0.0.1` | 服务绑定地址 |

## 安全说明

**本服务仅用于本地演示，不是生产配置。**

仓库内置的占位密钥 `dev-shared-secret-change-me` 已随源码公开，**不具备任何保密性**。为防止这个模式被当作范例抄进真实项目，服务启动时会做一次自检：

- 占位密钥 + 绑定 `127.0.0.1` → 放行，打一条 WARN（本地演示的正常形态，**不影响使用**）
- 占位密钥 + 绑定对外地址（如 `0.0.0.0`）→ **启动失败**，要求先设置 `CALLER_SECRET`

若要对外提供服务，请设置强随机密钥并与调用方侧保持一致：

```sh
export CALLER_SECRET="$(openssl rand -hex 32)"
```

生产环境应进一步把共享密钥换成 mTLS / OAuth 服务间凭据。

## 链路追踪（可选）

所有工具接受可选的 `traceId`。传入后，查询工具会在返回文本前添加一行 `[mcp-timing]`，结构化数据保持不变。计时按实际操作累计，`auth` 表示身份校验，`db` 表示 Repository 执行查询的累计耗时，`upstream` 表示 HTTP 客户端请求的累计耗时，`total` 表示本次工具调用总耗时。未执行的操作不产生对应字段。返回 `String` 的工具始终保留原文。

## 开发与测试工具

工程使用 MCP Java SDK 0.17.2 和独立的 `org.springaicommunity:mcp-annotations:0.8.0`。新建工具类时，使用 `@Component` 并实现 `McpTools` 接口。Spring 自动收集这些 Bean，按 `@Order` 排序。注解库按 Java 方法名扫描每个类中的 `@McpTool`，无需修改 `McpServerConfig`。当前统一发布只读工具，工具名必须唯一。

```java
@Component
public class ExampleTools implements McpTools {

    @Resource
    private OrderService orderService;

    @McpTool(name = "recent_orders", description = "查询当前用户的近期订单")
    public List<OrderSummary> recentOrders() {
        return orderService.listFor(CallerContext.getUserId());
    }

    @PublicTool
    @McpTool(name = "ping", description = "检查连通性")
    public String ping() {
        return "pong";
    }
}
```

- **默认鉴权**。框架校验 `callerToken` 后才调用方法。业务代码通过 `CallerContext.getUserId()` 读取已验证身份，调用结束时恢复外层上下文。
- **匿名访问**。只在允许公开的方法上添加 `@PublicTool`。公开方法不接收 `callerToken`，也不会继承外层用户身份。
- **参数与结果**。只声明业务参数，使用 `@McpToolParam` 描述。Maven 已开启 `-parameters`。`callerToken` 和 `traceId` 由拦截器处理。对象和列表同时返回 JSON 文本及结构化结果。列表工具 `list_xxx` 的结构化字段名为 `xxx`，其他列表使用 `items`。
- **异常处理**。允许对外展示的提示使用 `BusinessException`。底层 SQL 和请求异常详情不直接返回调用方。

Streamable HTTP 和 SSE 共享同一份工具清单，MCP SDK 的 Servlet 处理 `/mcp`、`/sse` 和 `/message`。

### 用现有 MySQL 验证查询工具

```sh
mvn -s maven-settings.xml -Dtest=MySqlLookupIT test
```

测试直接使用 `application.yml` 和环境变量指定的订单库、工单库，需要演示用户 6 名下已有订单和工单。测试服务只监听本机随机端口，通过 `/mcp` 查询两个列表和各一条详情，与数据库直接查询的结果比对，再验证用户 7 无法读取这些详情。测试关闭 Flyway 和 SQL 初始化，只执行查询，不创建表或导入数据。

### 离线回归测试

`mvn -s maven-settings.xml test` 验证两种传输的工具发现和调用。离线查询测试使用两个独立的 H2 内存库，订单库执行 V1 至 V4 的 Flyway 迁移。天气测试访问本机模拟 HTTP 服务。此命令不连接现有 MySQL。

## 重新生成种子数据

```sh
python3 test-support/generate_seed.py
```

会重写 `src/main/resources/db/migration/V2__sample_orders.sql`（100 条订单 + 15 个商品 + 物流轨迹）。注意：重新生成后需同步核对演示账号归属（V3/V4）与本文档的账号对照表。

## 目录结构

```
src/main/java/com/example/mcptest/
  McpTestApplication.java          # 应用启动入口
  config/
    McpServerConfig.java           # Streamable HTTP / SSE 传输与 Server 装配、工具汇总
    McpToolProvider.java           # 扫描工具方法，检查工具名是否重复
    McpToolInterceptor.java        # 参数校验、鉴权、追踪、结果转换和异常处理
    CsDbConfig.java                # 独立的工单库 JdbcClient
  tool/
    McpTools.java                  # 自动收集工具组件的标记接口
    OrderTools.java                # get_order / list_orders
    TicketTools.java               # get_ticket / list_tickets
    WorldDataTools.java            # 城市、天气、海拔、空气质量
    VerificationTools.java         # sum_amounts / echo_ping
  service/                         # OrderService、TicketService、WorldDataService 接口
    impl/
      OrderServiceImpl.java        # 只读事务、订单详情组装和列表上限
      TicketServiceImpl.java       # 当前用户工单详情和最近 20 条工单
      WorldDataServiceImpl.java    # 城市校验、定位和查询结果组装
  repository/
    OrderRepository.java           # 订单、商品和物流 SQL
    TicketRepository.java          # 独立工单库查询和未初始化错误识别
  client/
    OpenMeteoClient.java           # 外部 API 的地址、参数和 HTTP 请求
  dto/                             # OrderSummary、OrderView、TicketView
  exception/
    BusinessException.java         # 可返回给调用方的业务提示
    TicketDataNotInitializedException.java  # 工单库或表缺失时的初始化提示
  security/
    PublicTool.java                # 允许指定方法匿名调用
    CallerContext.java             # 当前同步调用的用户身份
    CallerAuth.java                # 校验 callerToken 并提取用户 ID
  bootstrap/
    StartupSafetyCheck.java        # 演示密钥与监听地址的启动检查
  observability/
    Traced.java                    # traceId 传播与分段计时
src/test/java/com/example/mcptest/security/
  DevTokenPrinter.java             # 本地演示令牌签发 CLI
demo-setup/cs_ticket_demo.sql      # 工单演示数据（可选，手工执行）
test-support/generate_seed.py      # 订单种子数据生成脚本
```

## License

[MIT](LICENSE)
