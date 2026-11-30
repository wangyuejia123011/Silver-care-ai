package com.elderly.controller;

import com.elderly.common.R;
import com.elderly.entity.ElderlyUser;
import com.elderly.entity.FamilyBind;
import com.elderly.mapper.ElderlyUserMapper;
import com.elderly.service.FamilyBindService;
import jakarta.annotation.Resource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 家属端「手机号验证码登录 + 邀请码绑定」（演示模式）
 *
 * 设计：
 * - 短信验证码不真实发送，后端生成 6 位码存 Redis（5 分钟），
 *   演示模式在响应里回传 demoCode，前端直接显示供老人/家属输入。
 * - 手机号在 family_bind 中已绑定（role=family）→ 登录成功拿到家属 openId。
 * - 未绑定 → 家属输入老人端生成的邀请码，校验后新建绑定再登录。
 * - Redis 不可用时降级为进程内内存 Map（重启失效，仅演示）。
 */
@RestController
@RequestMapping("/api/family-login")
public class FamilyLoginController {

    private static final Logger log = LoggerFactory.getLogger(FamilyLoginController.class);

    private static final String SMS_KEY = "fmlogin:sms:";
    private static final String INVITE_KEY = "fmlogin:invite:";
    private static final Duration SMS_TTL = Duration.ofMinutes(5);
    private static final Duration INVITE_TTL = Duration.ofMinutes(10);

    /** Redis 不可用时的内存兜底（key -> value） */
    private final ConcurrentHashMap<String, String> memoryStore = new ConcurrentHashMap<>();

    @Resource(name = "stringRedisTemplate")
    private StringRedisTemplate redis;

    @Resource
    private FamilyBindService familyBindService;
    @Resource
    private ElderlyUserMapper elderlyUserMapper;

    /** 生成 6 位数字码 */
    private String randomCode() {
        return String.format("%06d", ThreadLocalRandom.current().nextInt(0, 1000000));
    }

    private void save(String key, String value, Duration ttl) {
        try {
            redis.opsForValue().set(key, value, ttl);
        } catch (Exception e) {
            log.debug("Redis不可用，验证码/邀请码降级存内存: {}", e.getMessage());
            memoryStore.put(key, value);
        }
    }

    private String load(String key) {
        try {
            return redis.opsForValue().get(key);
        } catch (Exception e) {
            return memoryStore.get(key);
        }
    }

    private void remove(String key) {
        try {
            redis.delete(key);
        } catch (Exception e) {
            // ignore
        }
        memoryStore.remove(key);
    }

    /**
     * 0. 查当前微信已绑定的老人（家属再次进入时免输入邀请码）
     */
    @GetMapping("/my-binds")
    public R<?> myBinds(@RequestParam String openId) {
        if (openId == null || openId.isBlank()) return R.success(java.util.List.of());
        return R.success(familyBindService.listByOpenId(openId));
    }

    /**
     * 1. 发送验证码（演示模式：直接返回 code）
     */
    @PostMapping("/sms/send")
    public R<Map<String, Object>> sendSms(@RequestBody Map<String, Object> body) {
        String phone = body.get("phone") == null ? null : String.valueOf(body.get("phone")).trim();
        if (phone == null || !phone.matches("\\d{11}")) {
            return R.fail(400, "请输入正确的11位手机号");
        }
        String code = randomCode();
        save(SMS_KEY + phone, code, SMS_TTL);
        log.info("【演示模式】手机号 {} 验证码={}", phone, code);

        Map<String, Object> data = new HashMap<>();
        data.put("demoCode", code);          // 演示模式：前端直接显示
        data.put("ttl", SMS_TTL.getSeconds());
        return R.success("验证码已生成（演示模式）", data);
    }

    /**
     * 2. 校验验证码 + 判断是否已绑定
     * 返回 bound=true 时带 openId/name/elderlyName；bound=false 时需走邀请码绑定。
     */
    @PostMapping("/sms/verify")
    public R<Map<String, Object>> verifySms(@RequestBody Map<String, Object> body) {
        String phone = body.get("phone") == null ? null : String.valueOf(body.get("phone")).trim();
        String code = body.get("code") == null ? null : String.valueOf(body.get("code")).trim();
        if (phone == null || code == null) {
            return R.fail(400, "手机号和验证码不能为空");
        }
        String expect = load(SMS_KEY + phone);
        if (expect == null) {
            return R.fail(400, "验证码已过期，请重新获取");
        }
        if (!expect.equals(code)) {
            return R.fail(400, "验证码不正确");
        }
        remove(SMS_KEY + phone);   // 一次性使用

        FamilyBind bind = familyBindService.getByPhone(phone);
        Map<String, Object> data = new HashMap<>();
        if (bind != null) {
            data.put("bound", true);
            data.put("bindId", bind.getId());
            data.put("openId", bind.getOpenId());
            data.put("name", bind.getName());
            data.put("elderlyName", bind.getElderlyName());
            data.put("elderlyAddress", bind.getElderlyAddress());
        } else {
            data.put("bound", false);
            data.put("needInvite", true);
        }
        return R.success(data);
    }

    /**
     * 3. 老人端生成邀请码（关联老人 openId → elderlyUserId）
     * 演示模式在响应里返回 code，老人把它念/展示给家属。
     */
    @PostMapping("/invite/generate")
    public R<Map<String, Object>> generateInvite(@RequestBody Map<String, Object> body) {
        String elderOpenId = body.get("elderOpenId") == null ? null : String.valueOf(body.get("elderOpenId")).trim();
        if (elderOpenId == null || elderOpenId.isBlank()) {
            return R.fail(400, "缺少老人身份");
        }
        ElderlyUser elder = elderlyUserMapper.selectByOpenId(elderOpenId);
        if (elder == null) {
            return R.fail(404, "未找到老人档案，请先完善资料");
        }
        String code = randomCode();
        // value = elderlyUserId，供绑定时直接定位老人
        save(INVITE_KEY + code, String.valueOf(elder.getId()), INVITE_TTL);

        Map<String, Object> data = new HashMap<>();
        data.put("code", code);
        data.put("elderName", elder.getName());
        data.put("ttl", INVITE_TTL.getSeconds());
        log.info("【演示模式】老人 {} 生成邀请码={}", elderOpenId, code);
        return R.success("邀请码已生成", data);
    }

    /**
     * 4. 家属用老人给的邀请码绑定（手机号选填，方便后续回拨/找回，不阻断首次绑定）
     */
    @PostMapping("/invite/bind")
    public R<Map<String, Object>> bindByInvite(@RequestBody Map<String, Object> body) {
        String phone = body.get("phone") == null ? null : String.valueOf(body.get("phone")).trim();
        String inviteCode = body.get("inviteCode") == null ? null : String.valueOf(body.get("inviteCode")).trim();
        String familyOpenId = body.get("familyOpenId") == null ? null : String.valueOf(body.get("familyOpenId")).trim();
        String name = body.get("name") == null ? null : String.valueOf(body.get("name")).trim();
        if (phone != null && !phone.isBlank() && !phone.matches("\\d{11}")) {
            return R.fail(400, "手机号请填写11位数字");
        }
        if (phone != null && phone.isBlank()) phone = null;
        if (familyOpenId == null || familyOpenId.isBlank()) {
            return R.fail(400, "缺少微信身份，请在微信中打开");
        }
        if (inviteCode == null || inviteCode.isBlank()) {
            return R.fail(400, "请输入老人给的邀请码");
        }
        String elderIdStr = load(INVITE_KEY + inviteCode);
        if (elderIdStr == null) {
            return R.fail(400, "邀请码无效或已过期，请让老人重新生成");
        }
        // 手机号已被别的家属绑定（没填手机号时跳过）
        if (phone != null) {
            FamilyBind exists = familyBindService.getByPhone(phone);
            if (exists != null) {
                return R.fail(400, "该手机号已绑定其他家属");
            }
        }
        Long elderId;
        try {
            elderId = Long.valueOf(elderIdStr);
        } catch (NumberFormatException e) {
            return R.fail(400, "邀请码数据异常");
        }
        FamilyBind bind = new FamilyBind();
        bind.setElderlyUserId(elderId);
        bind.setRole("family");
        bind.setName(name == null || name.isBlank() ? "家属" : name);
        bind.setPhone(phone);
        bind.setOpenId(familyOpenId);
        bind.setNotifyEnabled(1);
        try {
            familyBindService.addBind(bind);
        } catch (Exception e) {
            log.error("邀请码绑定失败", e);
            return R.fail(500, "绑定失败：" + e.getMessage());
        }
        remove(INVITE_KEY + inviteCode);   // 邀请码一次性使用

        Map<String, Object> data = new HashMap<>();
        data.put("openId", familyOpenId);
        data.put("bindId", bind.getId());
        data.put("name", bind.getName());
        data.put("elderlyUserId", elderId);
        ElderlyUser elder = elderlyUserMapper.selectById(elderId);
        data.put("elderlyName", elder == null ? "" : elder.getName());
        return R.success("绑定成功", data);
    }
}
