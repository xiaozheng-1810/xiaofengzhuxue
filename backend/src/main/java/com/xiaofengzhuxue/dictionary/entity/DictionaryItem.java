package com.xiaofengzhuxue.dictionary.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

@TableName("sys_dict_item")
public class DictionaryItem {
    public static final String ACTIVE = "ACTIVE";
    public static final String DISABLED = "DISABLED";

    @TableId(type = IdType.AUTO)
    private Long id;
    private String dictCode;
    private String itemCode;
    private String label;
    private String status;

    public DictionaryItem() {}

    public DictionaryItem(String dictCode, String itemCode, String label) {
        this.dictCode = dictCode;
        this.itemCode = itemCode;
        this.label = label;
        this.status = ACTIVE;
    }

    public Long getId() { return id; }
    public String getDictCode() { return dictCode; }
    public String getItemCode() { return itemCode; }
    public String getLabel() { return label; }
    public String getStatus() { return status; }
}
