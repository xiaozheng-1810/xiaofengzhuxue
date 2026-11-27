# 学院字典分层示例

用于工程基线建立后实现 `GET /api/dictionaries/colleges`。接口文档定义匿名可读的启用项和后台维护权限。表 `sys_dict_item` 以 `dict_code` 分组，`item_code` 和 `label` 分别映射为响应的 `code` 和 `name`。启停使用迁移与枚举中已定义的值，历史引用保留原 ID。 [接口第 10 节](../../../开发文档/接口文档.md#10-系统管理数据字典与运行维护) · [数据库设计](../../../开发文档/数据库设计.md#31-账号资格与基础资料) · [需求 38](../../../需求文档/38_基础数据维护.md)

| 文件 | 实现要点 |
| --- | --- |
| `dictionary/controller/DictionaryController.java` | 在项目统一 `/api` 前缀下映射 `/dictionaries/{dictType}`，返回 `DictionaryItem[]` 的统一 JSON 响应。允许公开读取的类别按接口约定解析，地点走独立授权端点。 |
| `dictionary/service/DictionaryService.java` | 提供 `List<DictionaryItemResponse> listActiveItems(String dictType)`。后台新增、改名和停用使用各自的写用例。 |
| `dictionary/service/impl/DictionaryServiceImpl.java` | 将 `dictType` 映射到固定字典组，查询该组启用项，转换为 DTO。后台写用例校验系统管理权限和相应数据条件，并在事务内保存审计。CSRF 由 Spring Security 过滤链处理。 |
| `dictionary/mapper/DictionaryItemMapper.java` | 继承 `BaseMapper<DictionaryItemEntity>`。简单列表按组和启用状态过滤，可使用 `sort_order`、`id` 作稳定排序。 |
| `dictionary/dto/DictionaryItemResponse.java` | `itemId` 为字符串，`code`、`name` 为字符串，`active` 为布尔值。`address` 适用于地点，学院响应按可选字段约定处理。 |
| `dictionary/entity/DictionaryItemEntity.java` | 映射 `sys_dict_item` 的实际列，Java 字段沿用 Java 命名风格。 |

## Mapper XML 写法

若业务需要把列表查询显式写成 SQL，可用以下映射作为参考。`com.example` 是示例包前缀，项目有工程基线时使用实际包名。下面的 `activeStatus` 参数由 Service 从持久化枚举取得。

```java
List<DictionaryItemEntity> selectActiveItems(
        @Param("dictCode") String dictCode,
        @Param("activeStatus") String activeStatus);
```

```xml
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE mapper PUBLIC "-//mybatis.org//DTD Mapper 3.0//EN"
    "https://mybatis.org/dtd/mybatis-3-mapper.dtd">
<mapper namespace="com.example.dictionary.mapper.DictionaryItemMapper">
    <resultMap id="dictionaryItem" type="com.example.dictionary.entity.DictionaryItemEntity">
        <id property="id" column="id"/>
        <result property="dictCode" column="dict_code"/>
        <result property="itemCode" column="item_code"/>
        <result property="label" column="label"/>
        <result property="sortOrder" column="sort_order"/>
        <result property="status" column="status"/>
    </resultMap>

    <select id="selectActiveItems" resultMap="dictionaryItem">
        SELECT id, dict_code, item_code, label, sort_order, status
        FROM sys_dict_item
        WHERE dict_code = #{dictCode}
          AND status = #{activeStatus}
        ORDER BY sort_order, id
    </select>
</mapper>
```

验证同组启用项、同组停用项和其他组启用项同时存在时，公开接口只返回同组启用项。再核对空组返回 `[]`、`itemId` 是 JSON 字符串，以及停用后历史认证仍能展示原学院。后台写操作另验证权限与审计记录。
