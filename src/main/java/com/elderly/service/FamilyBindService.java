package com.elderly.service;

import com.elderly.entity.FamilyBind;

import java.util.List;

/**
 * 家属/护工绑定关系服务
 *
 * 从 FamilyNotifyController 中下沉 Mapper 调用，统一分层架构。
 */
public interface FamilyBindService {

    /** 查询老人的所有绑定关系 */
    List<FamilyBind> listByElderlyUserId(Long elderlyUserId);

    /** 查询老人的启用通知的绑定关系（notifyEnabled=1） */
    List<FamilyBind> listEnabledByElderlyUserId(Long elderlyUserId);

    /** 按 openId 查询绑定关系（家属端登录） */
    FamilyBind getByOpenId(String openId);

    /** 按 openId 查询全部绑定（一个家属绑定多位老人时用） */
    List<FamilyBind> listByOpenId(String openId);

    /** 按手机号查询家属绑定（手机号验证码登录用） */
    FamilyBind getByPhone(String phone);

    /** 新增绑定 */
    FamilyBind addBind(FamilyBind bind);

    /** 更新绑定（更新 openId / 通知开关等） */
    FamilyBind updateBind(FamilyBind bind);

    /** 解除绑定 */
    boolean deleteBind(Long id);

    /** 根据ID查询 */
    FamilyBind getById(Long id);

    /** 该家属 openId 是否已设置入口密码 */
    boolean hasPassword(String openId);

    /** 设置/重置家属端入口密码（明文由调用方传入，内部加盐哈希） */
    void setPassword(String openId, String rawPassword);

    /** 校验家属端入口密码 */
    boolean verifyPassword(String openId, String rawPassword);
}
