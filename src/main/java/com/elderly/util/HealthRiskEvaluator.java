package com.elderly.util;

import com.elderly.entity.HealthRecord;

/**
 * 统一健康风险评估工具类
 *
 * 集中管理所有健康指标的阈值和分级逻辑，消除 HealthAgent 和 HealthRecordServiceImpl
 * 中的重复代码，确保风险评级标准一致。
 *
 * 风险分级标准：
 *   high   —— 达到高危阈值，需立即通知家属/护工并自动生成工单
 *   medium —— 达到关注阈值，需通知家属/护工
 *   low    —— 指标正常，无需通知
 */
public class HealthRiskEvaluator {

    // ==================== 血压阈值 ====================
    /** 收缩压高危阈值（达到此值即高危：≥180） */
    public static final int SYS_HIGH = 180;
    /** 舒张压高危阈值（达到此值即高危：≥110） */
    public static final int DIA_HIGH = 110;
    /** 收缩压中危阈值（高于此值为中危，低于此值且≥90为正常） */
    public static final int SYS_MEDIUM = 140;
    /** 收缩压偏低阈值（低于此值为中危） */
    public static final int SYS_LOW = 90;
    /** 舒张压中危阈值 */
    public static final int DIA_MEDIUM = 90;

    // ==================== 心率阈值 ====================
    /** 心率高危上限 */
    public static final int HR_HIGH_MAX = 120;
    /** 心率高危下限 */
    public static final int HR_HIGH_MIN = 50;
    /** 心率中危上限 */
    public static final int HR_MEDIUM_MAX = 100;
    /** 心率中危下限 */
    public static final int HR_MEDIUM_MIN = 60;

    // ==================== 血糖阈值 ====================
    /** 血糖高危上限（mmol/L） */
    public static final double BS_HIGH_MAX = 11.1;
    /** 血糖高危下限 */
    public static final double BS_HIGH_MIN = 3.9;
    /** 血糖中危上限 */
    public static final double BS_MEDIUM_MAX = 7.0;
    /** 血糖中危下限 */
    public static final double BS_MEDIUM_MIN = 4.4;

    // ==================== 体温阈值 ====================
    /** 体温高危阈值（℃） */
    public static final double TEMP_HIGH = 39.0;
    /** 体温中危阈值 */
    public static final double TEMP_MEDIUM = 37.5;

    /** 参与分级与文案生成的四项指标，所有遍历共用这一份，避免各处各写一套 */
    private static final String[] METRIC_KEYS = {"bp", "hr", "bs", "temp"};

    // ==================== 高危症状关键词 ====================
    public static final String[] HIGH_RISK_SYMPTOMS = {
            "胸痛", "心绞痛", "心梗",
            "摔倒", "跌倒", "晕倒", "昏迷", "晕厥",
            "呼吸困难", "喘不上气", "窒息",
            "抽搐", "意识不清", "意识模糊", "口吐白沫",
            "中风", "卒中",
            "大出血", "呕血", "咯血"
    };

    /**
     * 评估健康记录的风险等级
     *
     * @param record 健康记录（指标可为null，null表示未测量该指标）
     * @return 风险等级：high / medium / low
     */
    public static String evaluateRisk(HealthRecord record) {
        if (record == null) return "low";
        // 分级完全由 stateOf 判定：任一 high（含高危症状）→ high，否则任一 medium → medium
        if (isHighRisk(record)) return "high";
        if (isMediumRisk(record)) return "medium";
        return "low";
    }

    /**
     * 单一判定入口：某一项指标处于 high / medium / low / none（未测）。
     * 阈值只在这里写一遍，分级、数据摘要、告警文案全部复用它，杜绝多处手写判断互相打架。
     */
    public static String stateOf(HealthRecord record, String key) {
        if (record == null) return "none";
        switch (key) {
            case "bp": {
                Integer s = record.getSystolicPressure(), d = record.getDiastolicPressure();
                if (s == null && d == null) return "none";
                if ((s != null && s >= SYS_HIGH) || (d != null && d >= DIA_HIGH)) return "high";
                if ((s != null && (s >= SYS_MEDIUM || s < SYS_LOW)) || (d != null && d >= DIA_MEDIUM)) return "medium";
                return "low";
            }
            case "hr": {
                Integer v = record.getHeartRate();
                if (v == null) return "none";
                if (v > HR_HIGH_MAX || v < HR_HIGH_MIN) return "high";
                if (v > HR_MEDIUM_MAX || v < HR_MEDIUM_MIN) return "medium";
                return "low";
            }
            case "bs": {
                Double v = record.getBloodSugar();
                if (v == null) return "none";
                if (v > BS_HIGH_MAX || v < BS_HIGH_MIN) return "high";
                if (v > BS_MEDIUM_MAX || v < BS_MEDIUM_MIN) return "medium";
                return "low";
            }
            case "temp": {
                Double v = record.getTemperature();
                if (v == null) return "none";
                if (v >= TEMP_HIGH) return "high";
                if (v >= TEMP_MEDIUM) return "medium";
                return "low";
            }
            default:
                return "none";
        }
    }

    /**
     * 判断是否为高危（isAlert = 1）：任一指标 high，或语音含高危症状。
     */
    public static boolean isHighRisk(HealthRecord record) {
        if (record == null) return false;
        for (String key : METRIC_KEYS) {
            if ("high".equals(stateOf(record, key))) return true;
        }
        return record.getVoiceText() != null && containsHighRiskSymptom(record.getVoiceText());
    }

    /**
     * 判断是否为中危（未达到高危但达到中危阈值）
     */
    public static boolean isMediumRisk(HealthRecord record) {
        if (record == null) return false;
        for (String key : METRIC_KEYS) {
            if ("medium".equals(stateOf(record, key))) return true;
        }
        return false;
    }

    /**
     * 文本中是否包含高危症状关键词
     */
    public static boolean containsHighRiskSymptom(String text) {
        if (text == null || text.isBlank()) return false;
        for (String symptom : HIGH_RISK_SYMPTOMS) {
            if (text.contains(symptom)) return true;
        }
        return false;
    }

    /**
     * 生成高危警告文案（用于 isAlert=1 时的固定提示）
     * 只挑 stateOf 判为 high 的项，不在方法里另写阈值判断。
     */
    public static String buildHighRiskWarning(HealthRecord record) {
        StringBuilder sb = new StringBuilder("【高危预警】");
        if (record == null) {
            sb.append("指标异常，请立即休息并联系护工或就医！");
            return sb.toString();
        }

        for (String key : METRIC_KEYS) {
            if (!"high".equals(stateOf(record, key))) continue;
            sb.append(metricName(record, key)).append(" ").append(shortStateText(key, "high")).append("，");
        }
        sb.append("请立即休息并联系护工或就医！");
        return sb.toString();
    }

    /**
     * 逐项标注本次测得指标的状态（正常 / 偏高 / 偏低 / 高危），用大白话写清楚。
     * 供 LLM 数据摘要与规则提示共用同一套判定口径，避免 AI 只挑一项说、漏报发烧。
     * 判定全部走 stateOf，不在方法里另写阈值；只列本次真正测得的项。
     * 每项形如「血压120（正常）」「体温38度（偏高，属于发烧）」。
     */
    public static String buildMetricAnnotations(HealthRecord record) {
        if (record == null) return "";
        StringBuilder sb = new StringBuilder();
        for (String key : METRIC_KEYS) {
            String state = stateOf(record, key);
            if ("none".equals(state)) continue;
            String stateText = stateText(key, state);
            if (stateText == null) continue;
            sb.append(metricName(record, key)).append("（").append(stateText).append("）；");
        }
        return sb.toString();
    }

    /**
     * 只列出异常项（high / medium）的短文案，供告警标题使用。
     * 判定同样来自 stateOf，和分级、数据摘要完全同一口径。
     * 例：血压150/95 偏高、体温38度发烧 → 「血压150/95 偏高 体温38度 发烧」
     */
    public static String buildAbnormalPhrases(HealthRecord record) {
        if (record == null) return "";
        StringBuilder sb = new StringBuilder();
        for (String key : METRIC_KEYS) {
            String state = stateOf(record, key);
            if (!"high".equals(state) && !"medium".equals(state)) continue;
            sb.append(metricName(record, key)).append(" ").append(shortStateText(key, state)).append(" ");
        }
        return sb.toString().trim();
    }

    /** 指标名称 + 本次数值，朗读友好的大白话 */
    private static String metricName(HealthRecord r, String key) {
        switch (key) {
            case "bp": {
                Integer s = r.getSystolicPressure(), d = r.getDiastolicPressure();
                StringBuilder b = new StringBuilder("血压").append(s == null ? d : s);
                if (s != null && d != null) b.append("/").append(d);
                return b.toString();
            }
            case "hr": return "心率每分钟" + r.getHeartRate() + "次";
            case "bs": return "血糖" + trimNumber(r.getBloodSugar());
            case "temp": return "体温" + trimNumber(r.getTemperature()) + "度";
            default: return "";
        }
    }

    /** 逐项标注里括号内的状态词，完全按 stateOf 的结果映射，不重复判断数值 */
    private static String stateText(String key, String state) {
        if ("low".equals(state)) return "正常";
        if ("bp".equals(key)) return "high".equals(state) ? "偏高，比较严重" : "偏高";
        if ("hr".equals(key)) return "high".equals(state) ? "异常，比较严重" : "偏快或偏慢";
        if ("bs".equals(key)) return "high".equals(state) ? "异常，比较严重" : "偏高或偏低";
        if ("temp".equals(key)) return "high".equals(state) ? "偏高，属于高烧" : "偏高，属于发烧";
        return null;
    }

    /** 告警标题里的短状态词：体温直接说发烧，其余说偏高/异常 */
    private static String shortStateText(String key, String state) {
        if ("temp".equals(key)) return "high".equals(state) ? "高烧" : "发烧";
        if ("hr".equals(key)) return "high".equals(state) ? "异常" : "偏快或偏慢";
        if ("bs".equals(key)) return "high".equals(state) ? "异常" : "偏高或偏低";
        return "high".equals(state) ? "偏高，比较严重" : "偏高";
    }

    /** 去掉整数末尾的 .0，朗读和展示都更自然 */
    private static String trimNumber(double d) {
        if (d == Math.rint(d) && !Double.isInfinite(d)) return String.valueOf((long) d);
        return String.valueOf(d);
    }

    /**
     * 获取所有阈值的描述（可用于前端展示或接口返回）
     */
    public static java.util.Map<String, Object> getThresholds() {
        java.util.Map<String, Object> map = new java.util.LinkedHashMap<>();
        map.put("systolicPressure", java.util.Map.of("high", SYS_HIGH, "medium", SYS_MEDIUM, "low", SYS_LOW));
        map.put("diastolicPressure", java.util.Map.of("high", DIA_HIGH, "medium", DIA_MEDIUM));
        map.put("heartRate", java.util.Map.of("highMax", HR_HIGH_MAX, "highMin", HR_HIGH_MIN,
                "mediumMax", HR_MEDIUM_MAX, "mediumMin", HR_MEDIUM_MIN));
        map.put("bloodSugar", java.util.Map.of("highMax", BS_HIGH_MAX, "highMin", BS_HIGH_MIN,
                "mediumMax", BS_MEDIUM_MAX, "mediumMin", BS_MEDIUM_MIN));
        map.put("temperature", java.util.Map.of("high", TEMP_HIGH, "medium", TEMP_MEDIUM));
        return map;
    }

    /**
     * 分级文案（红黄绿统一口径）：
     *   high   —— 红色告警
     *   medium —— 黄色提醒
     *   low    —— 绿色正常
     */
    public static String levelText(String level) {
        if ("high".equals(level)) return "红色告警";
        if ("medium".equals(level)) return "黄色提醒";
        return "绿色正常";
    }

    /**
     * 分级配色（前端据此渲染红/黄/绿）：red / yellow / green
     */
    public static String levelColor(String level) {
        if ("high".equals(level)) return "red";
        if ("medium".equals(level)) return "yellow";
        return "green";
    }

    /**
     * 生成该分级对应的规则化提示文案（非大模型生成，供 SSE 与告警卡片复用）：
     *   high   —— 危急，固定高危预警 + 已通知家属护工
     *   medium —— 黄色提醒：建议复测 + 已通知家属关注
     *   low    —— 不输出规则提示，交由大模型做解释安抚
     */
    public static String buildLevelTip(HealthRecord record, String level) {
        if ("high".equals(level)) {
            return buildHighRiskWarning(record) + " 系统已通知家属和护工，马上会有人联系您！";
        }
        if ("medium".equals(level)) {
            // 异常项完全由三级规则引擎（stateOf）产出，这里只做文案拼接，不写死任何指标判断。
            // 兜底用分级口径 levelText，不再硬编码「指标偏高」。
            String abnormal = buildAbnormalPhrases(record);
            if (abnormal.isEmpty()) abnormal = levelText(level).replace("提醒", "需要留意");
            return abnormal + "，建议 1–2 小时后复测一次，多喝温水、注意休息，已通知家属关注。";
        }
        return "";
    }
}
