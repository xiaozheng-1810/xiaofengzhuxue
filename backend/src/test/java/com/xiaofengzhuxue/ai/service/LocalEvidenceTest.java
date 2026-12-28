package com.xiaofengzhuxue.ai.service;

import com.xiaofengzhuxue.policy.dto.PolicyDto.Chunk;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class LocalEvidenceTest {
    @Test
    void preventsLocalProtocolFromAppearingInGeneralChat() {
        assertTrue(LocalEvidence.containsControlLine("S1,S2"));
        assertTrue(LocalEvidence.containsControlLine("请查阅对应制度（S1）。"));
        assertTrue(LocalEvidence.containsControlLine("没有相关资料。\n\nNONE"));
        assertFalse(LocalEvidence.containsControlLine("你好！需要学习建议吗？"));
    }

    @Test
    void separatesAssumedConditionsFromQueriesAndOpenQuestions() {
        assertTrue(LocalEvidence.asksSufficiency("完成申请就可以开始工作吗？"));
        assertTrue(LocalEvidence.asksSufficiency("提交材料就代表审核通过了吗"));
        assertFalse(LocalEvidence.asksSufficiency("帮我查本月已确认的工时"));
        assertFalse(LocalEvidence.asksSufficiency("报名需要什么手续？"));
        assertFalse(LocalEvidence.asksSufficiency("候补登记后如何查看结果？"));
    }

    @Test
    void sourceComesFromSelectedSentenceEvenWhenChunkAndArticleNumbersDiffer() {
        var attendance = new Chunk("784", "1", "制度", "1", "第三条", null, null,
                "漏签退须补报。 [补报](../14.md) · [考勤](../13.md)", null);
        var hours = new Chunk("3", "1", "制度", "1", "第四条", null, null,
                "## 第四条 工时确认\n工时须确认。跨月工时按北京时间月初拆分。", null);
        var evidence = new LocalEvidence();
        assertTrue(evidence.render(List.of(attendance, hours)).contains("S3 跨月工时按北京时间月初拆分。"));
        assertEquals(List.of(new LocalEvidence.Sentence(hours, "跨月工时按北京时间月初拆分。")),
                evidence.select("S3,S3"));
        for (String invalid : List.of("S0", "S3,S4", "REF3", "S3 新增规定", "NONE", "S999999999999")) {
            assertTrue(evidence.select(invalid).isEmpty());
        }
    }
}
