package com.xiaofengzhuxue.ai.service;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ChatRecordsTest {
    @Test
    void registrationQuestionKeepsTheConditionButNeverAnAccountValue() {
        assertEquals("只注册了还没通过在校资格审核就能报名吗？",
                ChatRecords.maskQuestion("只注册了账号还没通过在校资格审核就能报名吗？"));
        assertEquals("注册了***，还没通过审核", ChatRecords.maskQuestion("注册了账号：demo42，还没通过审核"));
        assertEquals("我的***", ChatRecords.maskQuestion("我的账号是demo42"));
        assertEquals("注册未通过认证，***", ChatRecords.maskQuestion("注册账号未通过认证，密码：test"));
    }
}
