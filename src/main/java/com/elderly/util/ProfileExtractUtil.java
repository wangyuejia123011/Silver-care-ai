package com.elderly.util;

import com.alibaba.fastjson2.JSON;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

/**
 * AI 极简建档：把老人一段口语自我介绍（已由 ASR 转成文本）抽成档案字段草稿。
 *
 * 设计原则：**只产出草稿、不写库**。字段是否准确由老人/家属在前端大字确认后决定，
 * 避免 ASR 误把电话号码/病史听错就直接污染档案（高危预警要靠这些字段找人）。
 */
@Slf4j
@Component
public class ProfileExtractUtil {

    @Resource
    private LlmUtil llmUtil;

    private static final String SYSTEM_PROMPT =
            "你是老年人档案录入助手。用户会给一段老人的口语自我介绍或家属的口述，"
            + "请从中抽取档案字段，只输出一个 JSON 对象，不要解释、不要 Markdown 代码块。\n"
            + "字段与规则：\n"
            + "name：老人姓名（中文姓名，去掉'我叫''老人叫'等前缀）。\n"
            + "gender：'男'或'女'；只有明确说'我是男的/老头/大爷'或'我是女的/老太/大妈'才填，否则空字符串。\n"
            + "age：整数年龄的数字字符串；'六十八''68了''差两岁七十'都要尽量换算出数字，无法确定填空字符串。\n"
            + "phone：老人本人手机号，11位纯数字。\n"
            + "address：住址，去掉'住在''家住'等前缀。\n"
            + "emergencyContact：紧急联系人姓名，如'有事找我闺女张丽'里的'张丽'。\n"
            + "emergencyPhone：紧急联系人电话，11位纯数字。\n"
            + "remark：病史/健康备注，如'有糖尿病''高血压十年'，用简短中文概括。\n"
            + "重要：\n"
            + "- 口语数字要转阿拉伯数字：'幺'→1、'洞'→0、'六十八'→68。\n"
            + "- 电话只保留11位数字，去掉空格和分隔符；不足11位或明显不是电话的填空字符串。\n"
            + "- 若电话紧跟在紧急联系人之后（如'找我女儿张丽，电话139…'），判给 emergencyPhone；"
            + "明确说'我的电话'才填 phone。\n"
            + "- 没提到的字段一律填空字符串 ''，绝对不要编造、不要填'未知''无'。\n"
            + "只输出 JSON，例如 {\"name\":\"张丽\",\"age\":\"68\"}";

    /**
     * 从转写文本抽取档案草稿。
     *
     * @return 含 8 个字段的 Map（值均为 String，未识别为空串）；AI 不可用时返回 null，由调用方走手动填写兜底。
     */
    public Map<String, Object> extract(String text) {
        if (text == null || text.isBlank()) return null;
        String resp = null;
        try {
            resp = llmUtil.chatSync(SYSTEM_PROMPT, "请抽取：" + text);
        } catch (Exception e) {
            log.warn("档案结构化抽取调用异常: {}", e.getMessage());
        }
        if (resp == null || resp.isBlank()) return null;

        String json = stripJson(resp);
        if (json == null) return null;

        Map<String, Object> parsed;
        try {
            parsed = JSON.parseObject(json, Map.class);
        } catch (Exception e) {
            log.warn("档案结构化抽取 JSON 解析失败: {}", e.getMessage());
            return null;
        }
        if (parsed == null || parsed.isEmpty()) return null;

        Map<String, Object> draft = new HashMap<>();
        draft.put("name", str(parsed.get("name")));
        draft.put("gender", normalizeGender(str(parsed.get("gender"))));
        draft.put("age", digits(str(parsed.get("age"))));
        draft.put("phone", normalizePhone(str(parsed.get("phone"))));
        draft.put("address", str(parsed.get("address")));
        draft.put("emergencyContact", str(parsed.get("emergencyContact")));
        draft.put("emergencyPhone", normalizePhone(str(parsed.get("emergencyPhone"))));
        draft.put("remark", str(parsed.get("remark")));

        // 所有字段都空说明这次抽取没拿到任何东西，当失败处理
        boolean any = draft.values().stream().anyMatch(v -> v != null && !((String) v).isBlank());
        return any ? draft : null;
    }

    /** 截取 AI 返回里第一个 { 到最后一个 }，兼容 ```json 包裹和前后寒暄 */
    private static String stripJson(String resp) {
        int s = resp.indexOf('{');
        int e = resp.lastIndexOf('}');
        if (s < 0 || e <= s) return null;
        return resp.substring(s, e + 1);
    }

    private static String str(Object o) {
        if (o == null) return "";
        if (o instanceof Number) return String.valueOf(o);
        String s = String.valueOf(o).trim();
        return "null".equalsIgnoreCase(s) ? "" : s;
    }

    private static String normalizeGender(String s) {
        if (s.contains("女")) return "女";
        if (s.contains("男")) return "男";
        return "";
    }

    /** 年龄只留数字（'68岁'→68） */
    private static String digits(String s) {
        String d = s.replaceAll("\\D", "");
        return d == null || d.isEmpty() ? "" : d;
    }

    /** 电话只留数字，不足11位视为未识别 */
    private static String normalizePhone(String s) {
        String d = s.replaceAll("\\D", "");
        return d.length() == 11 ? d : "";
    }
}
