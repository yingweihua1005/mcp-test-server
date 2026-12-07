# MCP 测试 Server

演示 MCP（Model Context Protocol）工具能力的测试服务：提供订单查询、工单查询、实时天气地理等 **9 个工具**，同时支持 Streamable HTTP 与 SSE 两种传输方式。

> **数据全部虚构**：订单、收货人、手机号、地址、工单内容均为演示数据，手机号已掩码、地址只到区级，不含任何真实个人信息。

## 快速开始

### 1. 环境要求

- JDK 21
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
  java -cp target/classes com.example.mcptest.DevTokenPrinter

# 只签发指定 userId
CALLER_SECRET='dev-shared-secret-change-me' \
  java -cp target/classes com.example.mcptest.DevTokenPrinter 6
```

> 需先执行过一次 `mvn compile` 生成 `target/classes`。`DevTokenPrinter` 只是本地命令行工具，**不注册 Bean、不暴露 HTTP 端点**，服务运行时它不存在。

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

所有工具都接受一个可选的 `traceId` 入参。调用方注入后：

1. 本进程内所有日志自动携带该 traceId（MDC）；
2. 工具返回文本最前面附加一行 `[mcp-timing] traceId=... tool=... auth=..ms db=..ms total=..ms`；
3. 不传 `traceId` 时返回内容与不启用追踪时完全一致，schema 仅多一个可选参数，对共用调用方零破坏。

## 重新生成种子数据

```sh
python3 test-support/generate_seed.py
```

会重写 `src/main/resources/db/migration/V2__sample_orders.sql`（100 条订单 + 15 个商品 + 物流轨迹）。注意：重新生成后需同步核对演示账号归属（V3/V4）与本文档的账号对照表。

## 目录结构

```
src/main/java/com/example/mcptest/
  McpTestApplication.java     # 工具注册与两种传输装配
  CallerAuth.java             # callerToken 签发与校验（HMAC-SHA256）
  DevTokenPrinter.java        # 演示令牌签发 CLI（不注册 Bean）
  StartupSafetyCheck.java     # 占位密钥 + 对外绑定 的启动自检
  Traced.java                 # traceId 传播与分段计时
  OrderLookupService.java     # 订单查询（归属过滤）
  TicketLookupService.java    # 工单查询（归属过滤 + 未初始化降级）
  OrderMapper.java            # 订单 SQL（MyBatis-Plus）
  CsDbConfig.java             # 工单库只读数据源
  WorldDataService.java       # 天气 / 地理 / 空气质量上游调用
demo-setup/cs_ticket_demo.sql # 工单演示数据（可选，手工执行）
test-support/generate_seed.py # 订单种子数据生成脚本
```

## License

[MIT](LICENSE)
