# 制造工单与完工入库系统

## 项目功能

本系统用于管理制造工单从创建、生产报工到成品完工入库的流程，提供管理员和生产员工两种角色。

- 管理员可维护产品、创建和删除未完成工单，并查看生产看板、成品库存及入库记录。
- 生产员工可查看工单、开始生产并分次报工；报工达到计划量后，工单自动完成并生成对应的库存和入库记录。
- 工单列表支持状态和产品筛选、分页；生产看板展示状态统计和逾期工单。
- 系统校验角色权限和报工数量，避免超计划报工及同一工单重复入库。

## 项目文档

`docs/` 用于存放项目需求与开发规划文档。[PRD](docs/PRD.md) 描述业务范围、角色和验收标准；[开发计划](docs/DEVELOPMENT_PLAN.md) 记录按业务能力拆分的开发任务及对应验证方式。

## 本地环境

- Java 17 或更高版本。Maven Wrapper 固定使用 Maven 3.9.14，Java 编译目标为 17。
- Node.js 20.19+ 或 22.12+，npm 10 或更高版本。
- MySQL 8。数据库和本地账号需预先创建，项目不会自动建库或初始化业务表。

## 后端

在 PowerShell 中运行：

```powershell
cd backend
Copy-Item src/main/resources/application-local.properties.example src/main/resources/application-local.properties
```

编辑 `src/main/resources/application-local.properties`，填写本机 MySQL 的地址、数据库名和本地账号。该文件已加入 Git 忽略规则。

登录使用以下演示账号：

| 角色 | 账号 | 密码 |
| --- | --- | --- |
| 管理员 | `admin` | `123456` |
| 生产员工 | `worker` | `123456` |

首次运行时，在同一个 PowerShell 窗口设置演示账号环境变量：

```powershell
$env:AUTH_ADMIN_USERNAME = 'admin'
$env:AUTH_ADMIN_PASSWORD = '123456'
$env:AUTH_WORKER_USERNAME = 'worker'
$env:AUTH_WORKER_PASSWORD = '123456'
```

这些是公开的本地演示账号，仅用于开发和测试。账号在后端启动时从环境变量加载，密码以 BCrypt 编码后参与校验。

启动后端和前端后，打开 `http://localhost:5173` 登录。后端提供 `POST /api/auth/login`、`GET /api/auth/me` 和 `POST /api/auth/logout`；开发前端通过 Vite 将 `/api` 请求代理到后端。账号仅在内存中初始化，重启后仍从本地环境变量读取。

```powershell
.\mvnw.cmd clean verify
.\mvnw.cmd spring-boot:run -Dspring-boot.run.profiles=local
```

Spring Boot 默认端口为 `8080`。系统提供认证、产品管理、工单、报工和成品库存查询。工单列表为 `GET /api/work-orders`，可传 `page`、`size`、`status` 和 `productId`；详情为 `GET /api/work-orders/{id}`；管理员创建为 `POST /api/work-orders`；员工开始生产为 `POST /api/work-orders/{id}/start`，报工为 `POST /api/work-orders/{id}/reports`。管理员库存列表为 `GET /api/admin/inventory`，产品入库记录为 `GET /api/admin/inventory/{productId}/receipts`。工单列表默认每页 20 条，按创建时间倒序，单页最多 100 条。

完整验收流程如下：管理员登录后新增启用产品并创建工单；生产员工登录后开始工单并分次报工；报工累计达到计划量后工单自动完成并一次性入库；管理员重新登录或刷新页面，在“成品库存”中查看库存数量，并打开“入库记录”确认来源工单和数量。未发生入库的产品也会显示为 0 库存，库存接口仅允许管理员访问。

## 前端

在另一个 PowerShell 窗口运行：

```powershell
cd frontend
npm ci
npm run dev
```

开发服务器默认地址为 `http://localhost:5173`。生产构建命令为 `npm run build`。

## 数据库连接验收

提供 `MYSQL_HOST`、`MYSQL_PORT`、`MYSQL_DATABASE`、`MYSQL_USER` 和 `MYSQL_PASSWORD` 环境变量后，在 `backend` 目录执行：

```powershell
$env:MYSQL_HOST = 'localhost'
$env:MYSQL_PORT = '3306'
$env:RUN_MYSQL_INTEGRATION_TESTS = 'true'
.\mvnw.cmd -Dtest=MySqlConnectionTest test
```

根据本机数据库调整主机和端口。该测试通过 JDBC 执行 `SELECT 1`。未设置 `RUN_MYSQL_INTEGRATION_TESTS=true` 时会跳过，普通 `clean verify` 不依赖本机数据库。

## 开发过程与测试验收

- 开发过程：依据 PRD 和项目约定梳理业务需求，按可独立验收的业务能力推进。Java 后端开发使用本地 Codex Skill `$java-business-change` 辅助分析需求与边界、检查调用链和影响范围、制定测试并复核结果。该 Skill 属于本地开发工具，不随项目仓库发布。
- 编译：在 `backend` 目录运行 `.\mvnw.cmd clean verify`，验证后端编译、打包及构建流程。
- 单元测试：使用 ProductServiceTest 检查产品字段处理、重复编码和必填项等业务校验。
- 集成测试：检查数据库连接、产品新增查询更新和编码唯一约束，并通过数据库查询核对工单、报工明细、库存及入库记录的一致性；同时验证并发报工不会超计划或重复入库。
- 接口验证：使用 MockMvc 检查登录与角色权限、产品管理、工单状态流转、分次报工以及库存和入库记录接口。
- 页面端到端验证：通过浏览器分别以管理员和生产员工身份检查登录、产品维护、工单创建与开始生产、分次报工、库存查询和入库来源查看。
- 业务验收：管理员创建产品和工单，员工开始生产并分次报工至计划量，随后管理员确认工单完成、库存增加数量正确且入库记录关联来源工单；同时检查未授权操作和无效报工数量被拒绝。

## 已固定的主要依赖

- Spring Boot 3.5.16，Java 编译目标 17。
- Maven Wrapper 3.3.4，Maven 3.9.14。
- Vue 3.5.48，Vite 8.4.5，`@vitejs/plugin-vue` 6.1.2。
- MySQL Connector/J 版本由 Spring Boot 依赖管理固定。

本次验证使用本机 MySQL57 服务（MySQL 5.7.31），连接成功；这与项目规划的 MySQL 8 基线不同。MySQL 8 上的连接尚未验证。
