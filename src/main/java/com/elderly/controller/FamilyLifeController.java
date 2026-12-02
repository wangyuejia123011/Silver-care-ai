package com.elderly.controller;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.elderly.common.R;
import com.elderly.entity.DailyLifeStatus;
import com.elderly.entity.ElderlyUser;
import com.elderly.entity.FamilyBind;
import com.elderly.entity.FamilyMessage;
import com.elderly.mapper.DailyLifeStatusMapper;
import com.elderly.mapper.ElderlyUserMapper;
import com.elderly.mapper.FamilyBindMapper;
import com.elderly.mapper.FamilyMessageMapper;
import com.elderly.service.WxSubscribeService;
import jakarta.annotation.Resource;
import org.springframework.web.bind.annotation.*;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Base64;
import java.util.List;
import java.util.Map;

/**
 * 家属看板「今日生活状态」与「亲情留言」。
 *
 * 权限：
 * - 家属侧所有读写都校验 openId + bindId + elderlyUserId 三者一致，只能看当前绑定老人。
 * - 老人侧用 openId 反查 elderly_user，只能操作自己的状态与留言。
 * - 微信运动步数由老人端授权后同步；家属端只能估测，不能直接读老人微信数据。
 */
@RestController
@RequestMapping("/api/life")
public class FamilyLifeController {

    @Resource
    private DailyLifeStatusMapper statusMapper;
    @Resource
    private FamilyMessageMapper messageMapper;
    @Resource
    private FamilyBindMapper bindMapper;
    @Resource
    private ElderlyUserMapper userMapper;
    @Resource
    private WxSubscribeService wxSubscribeService;

    // ---------------- 家属侧 ----------------

    /** 家属代填/修改今日状态（心情、健康、估测步数） */
    @PostMapping("/status/save")
    public R<DailyLifeStatus> saveFamilyStatus(@RequestBody StatusReq req) {
        if (!checkFamilyBind(req.openId, req.elderlyUserId, req.bindId)) {
            return R.fail(403, "您没有该老人的操作权限");
        }
        return R.success("已保存", saveStatus(req.elderlyUserId, req));
    }

    /** 家属查看老人今日状态 */
    @GetMapping("/status")
    public R<DailyLifeStatus> getStatus(@RequestParam String openId,
                                        @RequestParam(required = false) Long bindId,
                                        @RequestParam Long elderlyUserId) {
        if (!checkFamilyBind(openId, elderlyUserId, bindId)) {
            return R.fail(403, "您没有该老人的查看权限");
        }
        return R.success(statusMapper.selectByUserIdAndDate(elderlyUserId, LocalDate.now()));
    }

    /** 家属发送留言 */
    @PostMapping("/message/send")
    public R<FamilyMessage> sendMessage(@RequestBody MessageReq req) {
        if (!checkFamilyBind(req.openId, req.elderlyUserId, req.bindId)) {
            return R.fail(403, "您没有该老人的操作权限");
        }
        if (req.content == null || req.content.isBlank()) {
            return R.fail("留言内容不能为空");
        }
        FamilyBind bind = bindMapper.selectById(req.bindId);
        FamilyMessage m = new FamilyMessage();
        m.setBindId(req.bindId);
        m.setElderlyUserId(req.elderlyUserId);
        m.setSenderOpenId(req.openId);
        m.setSenderName(bind != null && bind.getName() != null && !bind.getName().isBlank()
                ? bind.getName() : "家人");
        String content = req.content.trim();
        m.setContent(content.length() > 500 ? content.substring(0, 500) : content);
        m.setMsgType(req.msgType == null || req.msgType.isBlank() ? "text" : req.msgType);
        m.setAudioUrl(req.audioUrl == null ? "" : req.audioUrl);
        messageMapper.insert(m);
        return R.success("留言已发送", m);
    }

    /** 家属查看当前绑定下的留言（倒序，默认最多 20 条） */
    @GetMapping("/message/list")
    public R<List<FamilyMessage>> listMessages(@RequestParam String openId,
                                               @RequestParam(required = false) Long bindId,
                                               @RequestParam Long elderlyUserId,
                                               @RequestParam(defaultValue = "20") int limit) {
        if (!checkFamilyBind(openId, elderlyUserId, bindId)) {
            return R.fail(403, "您没有该老人的查看权限");
        }
        int lim = Math.max(1, Math.min(limit, 50));
        List<FamilyMessage> list = bindId == null
                ? messageMapper.selectRecentByElder(elderlyUserId, lim)
                : messageMapper.selectRecent(bindId, elderlyUserId, lim);
        return R.success(list);
    }

    // ---------------- 通知中心（家人留言收件箱） ----------------

    /**
     * 通知中心列表：按老人ID返回家人留言（倒序）。
     * 家属看板/老人首页的铃铛都走这里，展示的是「家属给这位老人留的言」，
     * 不再展示健康预警。只按 elderlyUserId 取，家人之间可见。
     */
    @GetMapping("/message/inbox")
    public R<List<FamilyMessage>> messageInbox(@RequestParam Long elderlyUserId,
                                               @RequestParam(defaultValue = "50") int limit) {
        if (elderlyUserId == null) return R.fail("缺少老人信息");
        int lim = Math.max(1, Math.min(limit, 100));
        return R.success(messageMapper.selectRecentByElder(elderlyUserId, lim));
    }

    /** 通知中心未读数：该老人未听的留言条数 */
    @GetMapping("/message/unread")
    public R<Map<String, Object>> messageUnread(@RequestParam Long elderlyUserId) {
        int count = elderlyUserId == null ? 0 : messageMapper.countUnreadByElder(elderlyUserId);
        return R.success("未读留言数", Map.of("count", count));
    }

    /** 通知中心：单条标为已听 */
    @PostMapping("/message/read-one")
    public R<Boolean> readOne(@RequestBody ReadReq req) {
        if (req.id == null || req.elderlyUserId == null) return R.fail("参数不完整");
        messageMapper.markOneRead(req.id, req.elderlyUserId);
        return R.success(true);
    }

    /** 通知中心：全部标为已听 */
    @PostMapping("/message/read-all")
    public R<Boolean> readAll(@RequestParam Long elderlyUserId) {
        if (elderlyUserId == null) return R.fail("缺少老人信息");
        messageMapper.markAllReadByElder(elderlyUserId);
        return R.success(true);
    }

    // ---------------- 老人侧 ----------------

    /** 老人查看自己今日状态 */
    @GetMapping("/elder/status")
    public R<DailyLifeStatus> elderStatus(@RequestParam String openId) {
        ElderlyUser user = resolveElder(openId);
        if (user == null) {
            return R.fail(403, "当前微信没有绑定老人档案");
        }
        return R.success(statusMapper.selectByUserIdAndDate(user.getId(), LocalDate.now()));
    }

    /** 老人一键报平安：心情 + 健康自报 */
    @PostMapping("/elder/status/save")
    public R<DailyLifeStatus> saveElderStatus(@RequestBody ElderStatusReq req) {
        ElderlyUser user = resolveElder(req.openId);
        if (user == null) {
            return R.fail(403, "当前微信没有绑定老人档案");
        }
        StatusReq s = new StatusReq();
        s.mood = req.mood;
        s.moodSource = "elder";
        s.health = req.health;
        s.healthSource = "elder";
        return R.success("已报平安", saveStatus(user.getId(), s));
    }

    /**
     * 老人端微信运动步数同步。
     * 前端 wx.getWeRunData 拿到 encryptedData + iv，配合 uni.login 的 code 一起提交。
     * 后端用 code 换 session_key 解密，只同步当前老人本人的步数。
     */
    @PostMapping("/elder/steps/werun")
    public R<DailyLifeStatus> syncWerun(@RequestBody WerunReq req) {
        if (req.code == null || req.code.isBlank()
                || req.encryptedData == null || req.encryptedData.isBlank()
                || req.iv == null || req.iv.isBlank()) {
            return R.fail("缺少微信运动授权数据");
        }
        Map<String, Object> session = wxSubscribeService.code2Session(req.code);
        if (!Boolean.TRUE.equals(session.get("success"))) {
            return R.fail(400, String.valueOf(session.get("errMsg")));
        }
        String openId = (String) session.get("openId");
        ElderlyUser user = resolveElder(openId);
        if (user == null) {
            return R.fail(403, "当前微信没有绑定老人档案");
        }
        if (req.elderlyUserId != null && !req.elderlyUserId.equals(user.getId())) {
            return R.fail(403, "只能同步本人的步数");
        }
        int steps;
        try {
            steps = decryptSteps(req.encryptedData, req.iv, (String) session.get("sessionKey"));
        } catch (Exception e) {
            return R.fail(400, "微信运动数据解密失败：" + e.getMessage());
        }
        if (steps < 0) {
            return R.fail("微信运动数据里没有步数");
        }
        StatusReq s = new StatusReq();
        s.steps = steps;
        s.stepsSource = "werun";
        return R.success("步数已同步", saveStatus(user.getId(), s));
    }

    /** 老人查看子女留言 */
    @GetMapping("/elder/message/list")
    public R<List<FamilyMessage>> elderMessages(@RequestParam String openId,
                                                @RequestParam(defaultValue = "20") int limit) {
        ElderlyUser user = resolveElder(openId);
        if (user == null) {
            return R.fail(403, "当前微信没有绑定老人档案");
        }
        return R.success(messageMapper.selectRecentByElder(user.getId(), Math.max(1, Math.min(limit, 50))));
    }

    /** 老人未听留言数：铃铛角标用，按 openId 解析老人 */
    @GetMapping("/elder/message/unread")
    public R<Map<String, Object>> elderMessageUnread(@RequestParam String openId) {
        ElderlyUser user = resolveElder(openId);
        int count = user == null ? 0 : messageMapper.countUnreadByElder(user.getId());
        return R.success("未听留言数", Map.of("count", count));
    }

    /** 老人标记留言已读/已听 */
    @PostMapping("/elder/message/read")
    public R<Boolean> elderRead(@RequestBody ReadReq req) {
        ElderlyUser user = resolveElder(req.openId);
        if (user == null || req.id == null || req.bindId == null) {
            return R.fail(403, "无权操作该留言");
        }
        messageMapper.markRead(req.id, req.bindId, user.getId());
        return R.success(true);
    }

    // ---------------- 内部方法 ----------------

    private DailyLifeStatus saveStatus(Long userId, StatusReq req) {
        LocalDate today = LocalDate.now();
        DailyLifeStatus s = new DailyLifeStatus();
        s.setUserId(userId);
        s.setStatusDate(today);
        s.setSteps(req.steps);
        s.setStepsSource(req.stepsSource);
        s.setMood(req.mood);
        s.setMoodSource(req.moodSource);
        s.setHealth(req.health);
        s.setHealthSource(req.healthSource);
        s.setRemark(req.remark);
        statusMapper.upsert(s);
        return statusMapper.selectByUserIdAndDate(userId, today);
    }

    private ElderlyUser resolveElder(String openId) {
        if (openId == null || openId.isBlank()) return null;
        try {
            return userMapper.selectByOpenId(openId);
        } catch (Exception e) {
            return null;
        }
    }

    private boolean checkFamilyBind(String openId, Long elderlyUserId, Long bindId) {
        if (openId == null || openId.isBlank() || elderlyUserId == null) return false;
        try {
            if (bindId != null) {
                FamilyBind b = bindMapper.selectById(bindId);
                return b != null && openId.equals(b.getOpenId())
                        && "family".equals(b.getRole())
                        && elderlyUserId.equals(b.getElderlyUserId());
            }
            List<FamilyBind> binds = bindMapper.selectListByOpenId(openId);
            if (binds == null) return false;
            for (FamilyBind b : binds) {
                if (b != null && elderlyUserId.equals(b.getElderlyUserId())) return true;
            }
        } catch (Exception e) {
            return false;
        }
        return false;
    }

    /** 微信运动加密数据解密：AES-128-CBC，key=session_key，iv=wx.getWeRunData 返回的 iv */
    private int decryptSteps(String encryptedData, String iv, String sessionKey) {
        if (sessionKey == null || sessionKey.isBlank()) {
            throw new IllegalArgumentException("session_key 缺失");
        }
        byte[] key = Base64.getDecoder().decode(sessionKey);
        byte[] ivBytes = Base64.getDecoder().decode(iv);
        byte[] data = Base64.getDecoder().decode(encryptedData);
        Cipher cipher;
        try {
            cipher = Cipher.getInstance("AES/CBC/PKCS5Padding");
            cipher.init(Cipher.DECRYPT_MODE,
                    new SecretKeySpec(key, "AES"), new IvParameterSpec(ivBytes));
            String plain = new String(cipher.doFinal(data), StandardCharsets.UTF_8);
            JSONObject json = JSON.parseObject(plain);
            JSONArray arr = json.getJSONArray("stepInfoList");
            if (arr == null || arr.isEmpty()) return -1;
            JSONObject last = arr.getJSONObject(arr.size() - 1);
            return last == null ? -1 : last.getIntValue("step");
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("解密失败：" + e.getMessage());
        }
    }

    // ---------------- 请求体 ----------------

    public static class StatusReq {
        public String openId;
        public Long bindId;
        public Long elderlyUserId;
        public Integer steps;
        public String stepsSource;
        public String mood;
        public String moodSource;
        public String health;
        public String healthSource;
        public String remark;
    }

    public static class MessageReq {
        public String openId;
        public Long bindId;
        public Long elderlyUserId;
        public String content;
        public String msgType;
        public String audioUrl;
    }

    public static class ElderStatusReq {
        public String openId;
        public String mood;
        public String health;
    }

    public static class WerunReq {
        /** wx.login 得到的临时凭证，后端换 session_key */
        public String code;
        public String encryptedData;
        public String iv;
        public Long elderlyUserId;
    }

    public static class ReadReq {
        public String openId;
        public Long id;
        public Long bindId;
        public Long elderlyUserId;
    }
}
