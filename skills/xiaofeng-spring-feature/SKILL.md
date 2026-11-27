---
name: xiaofeng-spring-feature
description: "在小蜂助学新增或修改 Spring Boot 后端用例时使用。按业务模块实现 Controller、Service、ServiceImpl、Mapper、按需 XML、DTO 和 Flyway 迁移，并核对接口契约及授权。"
---

# 小蜂助学 Spring Boot 用例开发

从工作区根目录查找 `backend/` 和项目文档。先定位需求编号与本轮裁定，再读取接口文档的通用约定和对应端点、数据库设计中的相关表与约束。用术语表统一业务命名。以 JDK 21、Spring Boot 3.5.x、Spring MVC、Maven、MyBatis-Plus 和 Flyway 为基线，先复用相邻用例和已存在的公共组件。 [需求索引](../../需求文档/00_需求索引.md) · [接口文档](../../开发文档/接口文档.md) · [数据库设计](../../开发文档/数据库设计.md) · [业务术语表](../../开发文档/业务术语表.md) · [技术选型](../../准备文档/技术选型.md)

## 从契约到代码

1. 明确 HTTP 方法、路径、请求与响应、业务前置状态、操作权限、数据范围和失败结果。字段缺省和显式 `null` 按端点定义处理，尤其是部分更新。将有影响的文档差异收敛到具体端点或字段，再决定实现口径。
2. 在业务包下设置 `controller`、`service`、`service/impl`、`mapper`、`dto` 和 `entity`，按用例选择涉及的文件。Controller 做请求绑定、Bean Validation 和 HTTP 映射，调用 Service 用例。Service 用业务动词命名，ServiceImpl 用构造器注入，负责授权、业务校验、持久化编排和事务。从 Spring 代理外部调用事务方法，涉及审计和通知时按契约与写入同事务提交。
3. 从安全上下文解析调用者和有效的学生或单位范围。在 Service 校验操作角色、权限与准入，在查询、更新和导出 SQL 上落实资源范围。具体资源不存在或在范围外统一返回 `404 NOT_FOUND`。复用统一响应和异常映射，使 Spring Security 过滤链中的认证及 CSRF 错误也遵循契约。 [接口通用约定](../../开发文档/接口文档.md#1-通用约定) · [数据权限](../../开发文档/数据库设计.md#5-关键索引与数据权限)
4. 简单数据访问使用 MyBatis-Plus `BaseMapper` 与显式条件。关联、汇总、带业务状态的更新和行锁可用 Mapper XML。把 XML 放在 `src/main/resources/mapper/<业务模块>/`，对齐扫描配置、接口全限定 `namespace`、语句 `id`、`@Param` 和结果列。值用 `#{}` 绑定，动态排序使用预定义列。存在新持久化约束时按 Flyway 计划落迁移，已应用的结构通过追加版本变更。
5. 输入输出用契约 DTO。ID 对外为字符串，金额用 `BigDecimal` 运算并序列化为两位小数字符串，工时用整数分钟。数据库时间点按 UTC 读写，响应统一 `+08:00`，业务日期与月份按 `Asia/Shanghai` 计算。分页用 `items/page/pageSize/total`，排序按端点约定并以 ID 打破并列。普通 JSON 响应包含 `code/message/data/traceId`，流式和下载按各自协议处理。

首次落地可读 [学院字典分层示例](references/dictionary-slice.md)。修改名额、幂等或跨行锁定时，再读 [MySQL 事务 Skill](../xiaofeng-mysql-transaction/SKILL.md)。

## 验收

通过正常端点验证响应状态、字段、错误码和 `X-Trace-Id`。按改动范围验证未授权、业务状态冲突、分页和序列化边界。用项目 Maven 入口执行相关验证，SQL、迁移和事务以 MySQL 8.0 集成结果为准。涉及 OpenAPI 时对照 Springdoc 输出与接口文档。交付中标明跑过的验证及受限项。
