package com.xiaofengzhuxue.dictionary.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.xiaofengzhuxue.dictionary.entity.DictionaryItem;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface DictionaryItemMapper extends BaseMapper<DictionaryItem> {
    String COLUMNS = "id, dict_code, item_code, label, status";
    String FILTERS = """
            WHERE dict_code = #{dictCode}
            <if test="status != null">AND status = #{status}</if>
            <if test="keyword != null">
                AND (label LIKE CONCAT('%', #{keyword}, '%') ESCAPE '!'
                  OR item_code LIKE CONCAT('%', #{keyword}, '%') ESCAPE '!')
            </if>
            """;

    @Select("SELECT " + COLUMNS + " " + """
            FROM sys_dict_item
            WHERE dict_code = #{dictCode} AND status = 'ACTIVE'
            ORDER BY sort_order, id
            """)
    List<DictionaryItem> listActive(@Param("dictCode") String dictCode);

    @Select("<script>SELECT COUNT(*) FROM sys_dict_item " + FILTERS + "</script>")
    long countItems(@Param("dictCode") String dictCode, @Param("status") String status,
                    @Param("keyword") String keyword);

    @Select("<script>SELECT " + COLUMNS + " FROM sys_dict_item " + FILTERS + """
            ORDER BY updated_at DESC, id DESC
            LIMIT #{pageSize} OFFSET #{offset}
            </script>
            """)
    List<DictionaryItem> listItems(@Param("dictCode") String dictCode, @Param("status") String status,
                                   @Param("keyword") String keyword, @Param("pageSize") int pageSize,
                                   @Param("offset") long offset);

    @Select("SELECT " + COLUMNS + " " + """
            FROM sys_dict_item WHERE id = #{id} AND dict_code = #{dictCode} FOR UPDATE
            """)
    DictionaryItem lockItem(@Param("dictCode") String dictCode, @Param("id") long id);

    @Update("""
            UPDATE sys_dict_item
            SET label = #{name}, status = #{status}, updated_at = CURRENT_TIMESTAMP(3)
            WHERE id = #{id} AND dict_code = #{dictCode}
            """)
    int updateItem(@Param("dictCode") String dictCode, @Param("id") long id, @Param("name") String name,
                   @Param("status") String status);
}
