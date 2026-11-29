package com.elderly.mapper;

import com.elderly.entity.FamilyBind;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface FamilyBindMapper {

    int insert(FamilyBind bind);

    int updateById(FamilyBind bind);

    int deleteById(@Param("id") Long id);

    FamilyBind selectById(@Param("id") Long id);

    List<FamilyBind> selectByElderlyUserId(@Param("elderlyUserId") Long elderlyUserId);

    List<FamilyBind> selectEnabledByElderlyUserId(@Param("elderlyUserId") Long elderlyUserId);

    FamilyBind selectByOpenId(@Param("openId") String openId);

    /** 按手机号查询家属绑定（手机号验证码登录用） */
    FamilyBind selectByPhone(@Param("phone") String phone);

    /** 按家属 openId 查询其绑定的全部老人（家属看板用） */
    List<FamilyBind> selectListByOpenId(@Param("openId") String openId);

    List<FamilyBind> selectByCaregiverId(@Param("caregiverId") Long caregiverId);

    /** 注销老人时清理其全部绑定关系（家属/护工） */
    int deleteByElderlyUserId(@Param("elderlyUserId") Long elderlyUserId);

    /** 单独读密码哈希（不进通用 resultMap，避免随绑定信息泄露到前端） */
    String selectPasswordByOpenId(@Param("openId") String openId);

    /** 设置/修改家属端密码哈希 */
    int updatePasswordByOpenId(@Param("openId") String openId, @Param("password") String password);
}
