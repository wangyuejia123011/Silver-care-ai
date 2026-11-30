package com.elderly.service.impl;

import com.elderly.entity.FamilyBind;
import com.elderly.mapper.FamilyBindMapper;
import com.elderly.service.FamilyBindService;
import jakarta.annotation.Resource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;

@Service
public class FamilyBindServiceImpl implements FamilyBindService {

    private static final Logger log = LoggerFactory.getLogger(FamilyBindServiceImpl.class);

    /** 家属端密码加盐（与哈希算法固定配对，改盐需用户重设密码） */
    private static final String PWD_SALT = "silver-care-family-v1:";

    @Resource
    private FamilyBindMapper familyBindMapper;

    @Override
    public List<FamilyBind> listByElderlyUserId(Long elderlyUserId) {
        return familyBindMapper.selectByElderlyUserId(elderlyUserId);
    }

    @Override
    public List<FamilyBind> listEnabledByElderlyUserId(Long elderlyUserId) {
        return familyBindMapper.selectEnabledByElderlyUserId(elderlyUserId);
    }

    @Override
    public FamilyBind getByOpenId(String openId) {
        return familyBindMapper.selectByOpenId(openId);
    }

    @Override
    public List<FamilyBind> listByOpenId(String openId) {
        if (openId == null || openId.isBlank()) return List.of();
        return familyBindMapper.selectListByOpenId(openId);
    }

    @Override
    public FamilyBind getByPhone(String phone) {
        return familyBindMapper.selectByPhone(phone);
    }

    @Override
    public FamilyBind addBind(FamilyBind bind) {
        if (bind.getElderlyUserId() == null || bind.getRole() == null || bind.getName() == null) {
            throw new IllegalArgumentException("老人ID、角色和姓名不能为空");
        }
        if (!"family".equals(bind.getRole()) && !"caregiver".equals(bind.getRole())) {
            throw new IllegalArgumentException("角色只能是 family 或 caregiver");
        }
        if (bind.getNotifyEnabled() == null) {
            bind.setNotifyEnabled(1);
        }
        familyBindMapper.insert(bind);
        log.info("新增绑定关系: elderlyUserId={}, role={}, name={}",
                bind.getElderlyUserId(), bind.getRole(), bind.getName());
        return bind;
    }

    @Override
    public FamilyBind updateBind(FamilyBind bind) {
        if (bind == null || bind.getId() == null) {
            throw new IllegalArgumentException("绑定ID不能为空");
        }
        if (bind.getOpenId() != null && bind.getOpenId().isBlank()) {
            bind.setOpenId(null);
        }
        int rows = familyBindMapper.updateById(bind);
        if (rows <= 0) {
            throw new IllegalArgumentException("未找到该绑定记录");
        }
        log.info("更新绑定关系: id={}, openId={}", bind.getId(), bind.getOpenId());
        return familyBindMapper.selectById(bind.getId());
    }

    @Override
    public boolean deleteBind(Long id) {
        int rows = familyBindMapper.deleteById(id);
        if (rows > 0) {
            log.info("解除绑定关系: id={}", id);
        }
        return rows > 0;
    }

    @Override
    public FamilyBind getById(Long id) {
        return familyBindMapper.selectById(id);
    }

    @Override
    public boolean hasPassword(String openId) {
        if (openId == null || openId.isBlank()) return false;
        String hash = familyBindMapper.selectPasswordByOpenId(openId);
        return hash != null && !hash.isBlank();
    }

    @Override
    public void setPassword(String openId, String rawPassword) {
        if (openId == null || openId.isBlank()) {
            throw new IllegalArgumentException("缺少家属身份标识");
        }
        if (rawPassword == null || rawPassword.length() < 4) {
            throw new IllegalArgumentException("密码至少4位");
        }
        int rows = familyBindMapper.updatePasswordByOpenId(openId, sha256(rawPassword));
        if (rows <= 0) {
            throw new IllegalArgumentException("未找到该家属绑定，无法设置密码");
        }
        log.info("家属端入口密码已设置: openId={}", openId);
    }

    @Override
    public boolean verifyPassword(String openId, String rawPassword) {
        if (openId == null || openId.isBlank() || rawPassword == null) return false;
        String hash = familyBindMapper.selectPasswordByOpenId(openId);
        return hash != null && hash.equals(sha256(rawPassword));
    }

    /** SHA-256 加盐哈希，转小写 hex */
    private static String sha256(String raw) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] bytes = md.digest((PWD_SALT + raw).getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : bytes) sb.append(String.format("%02x", b & 0xff));
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException("密码哈希计算失败", e);
        }
    }
}
