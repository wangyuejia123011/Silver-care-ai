package com.elderly.entity;

import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 老人每日生活状态：步数 / 心情 / 健康自报。
 * 一天一条，按 (user_id, status_date) 唯一。
 */
@Data
public class DailyLifeStatus {

    private Long id;

    /** 关联老人用户ID */
    private Long userId;

    private LocalDate statusDate;

    /** 当日步数 */
    private Integer steps;

    /** 步数来源：werun=微信运动 / estimate=家属估测 / manual=手工填写 */
    private String stepsSource;

    /** 心情：happy / ok / down */
    private String mood;

    /** 心情来源：elder / family */
    private String moodSource;

    /** 健康自报：good / sick / doctor */
    private String health;

    /** 健康来源：elder / family */
    private String healthSource;

    private String remark;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}
