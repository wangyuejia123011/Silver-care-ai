package com.elderly.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 子女给老人的留言。bind_id 决定可见范围，只看当前绑定关系。
 */
@Data
public class FamilyMessage {

    private Long id;

    /** 关联 family_bind.id */
    private Long bindId;

    /** 关联老人用户ID */
    private Long elderlyUserId;

    private String senderOpenId;

    /** 发送人称呼，如 儿子 / 女儿 */
    private String senderName;

    private String content;

    /** text / voice */
    private String msgType;

    /** 语音文件地址（预留） */
    private String audioUrl;

    /** 0=未读未听 1=已读已听 */
    private Integer readStatus;

    private LocalDateTime createTime;
}
