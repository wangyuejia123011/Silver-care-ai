package com.elderly.controller;

import com.elderly.common.R;
import com.elderly.entity.FamilyBind;
import com.elderly.entity.HealthNotify;
import com.elderly.mapper.FamilyBindMapper;
import com.elderly.service.FamilyBindService;
import com.elderly.service.HealthNotifyService;
import jakarta.annotation.Resource;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 家属/护工绑定与健康通知
 *
 * 优化：Controller 不再直接调用 Mapper，统一通过 Service 层操作，
 * 业务逻辑（参数校验、默认值设置）下沉到 Service 实现类。
 */
@RestController
@RequestMapping("/api")
public class FamilyNotifyController {

    @Resource
    private FamilyBindService familyBindService;
    @Resource
    private HealthNotifyService healthNotifyService;
    @Resource
    private FamilyBindMapper familyBindMapper;

    @GetMapping("/bind/list/{elderlyUserId}")
    public R<List<FamilyBind>> listBind(@PathVariable Long elderlyUserId) {
        return R.success(familyBindService.listByElderlyUserId(elderlyUserId));
    }

    @PostMapping("/bind")
    public R<FamilyBind> addBind(@RequestBody FamilyBind bind) {
        try {
            FamilyBind saved = familyBindService.addBind(bind);
            return R.success("绑定成功", saved);
        } catch (IllegalArgumentException e) {
            return R.fail(400, e.getMessage());
        }
    }

    @DeleteMapping("/bind/{id}")
    public R<Void> deleteBind(@PathVariable Long id) {
        familyBindService.deleteBind(id);
        return R.success("已解除绑定");
    }

    @PutMapping("/bind/{id}")
    public R<FamilyBind> updateBind(@PathVariable Long id, @RequestBody FamilyBind bind) {
        bind.setId(id);
        try {
            FamilyBind updated = familyBindService.updateBind(bind);
            return R.success("更新成功", updated);
        } catch (IllegalArgumentException e) {
            return R.fail(400, e.getMessage());
        }
    }

    /** 家属端登录：按 openId 查绑定关系 */
    @GetMapping("/bind/by-openid/{openId}")
    public R<FamilyBind> byOpenId(@PathVariable String openId) {
        FamilyBind bind = familyBindService.getByOpenId(openId);
        if (bind == null) {
            return R.fail(404, "未找到家属绑定");
        }
        return R.success(bind);
    }

    // ============ 家属端入口密码验证 ============
    // 老人端「我的」页的家属入口需输入密码才能进入家属身份。
    // 密码按家属 openId 存在 family_bind.password，只回传"是否已设置"，绝不回传哈希。

    /** 查询该家属是否已设置入口密码 */
    @GetMapping("/bind/password/status")
    public R<Map<String, Object>> passwordStatus(@RequestParam String openId) {
        Map<String, Object> data = new HashMap<>();
        data.put("hasPassword", familyBindService.hasPassword(openId));
        return R.success(data);
    }

    /** 首次设置 / 重置家属端入口密码 */
    @PostMapping("/bind/password/set")
    public R<Void> setPassword(@RequestBody Map<String, Object> body) {
        String openId = body.get("openId") == null ? null : String.valueOf(body.get("openId"));
        String password = body.get("password") == null ? null : String.valueOf(body.get("password"));
        try {
            familyBindService.setPassword(openId, password);
            return R.success("密码设置成功");
        } catch (IllegalArgumentException e) {
            return R.fail(400, e.getMessage());
        }
    }

    /** 校验家属端入口密码，通过才允许切换到家属身份 */
    @PostMapping("/bind/password/verify")
    public R<Void> verifyPassword(@RequestBody Map<String, Object> body) {
        String openId = body.get("openId") == null ? null : String.valueOf(body.get("openId"));
        String password = body.get("password") == null ? null : String.valueOf(body.get("password"));
        if (familyBindService.verifyPassword(openId, password)) {
            return R.success("验证通过");
        }
        return R.fail(403, "密码不正确");
    }

    /** 家属身份范围校验：带了 bindId 时只认当前这条绑定，防止借同一个 openId 看到别的老人 */
    private boolean validScope(String openId, Long bindId, Long elderlyUserId) {
        if (bindId == null) return true;
        if (openId == null || openId.isBlank()) return false;
        FamilyBind b = familyBindMapper.selectById(bindId);
        if (b == null || !openId.equals(b.getOpenId()) || !"family".equals(b.getRole())) return false;
        return elderlyUserId == null || elderlyUserId.equals(b.getElderlyUserId());
    }

    /** 只保留当前绑定老人的通知；老数据里 bind_id 为空的按老人ID兜底 */
    private List<HealthNotify> scopeNotifies(String openId, Long bindId, Long elderlyUserId) {
        List<HealthNotify> all = healthNotifyService.inboxByOpenId(openId);
        if (all == null) return List.of();
        if (bindId == null && elderlyUserId == null) return all;
        final Long eid = elderlyUserId;
        return all.stream()
                .filter(n -> n != null && (bindId != null
                        ? bindId.equals(n.getBindId())
                            || (n.getBindId() == null && eid != null && eid.equals(n.getElderlyUserId()))
                        : eid.equals(n.getElderlyUserId())))
                .toList();
    }

    @GetMapping("/notify/inbox")
    public R<List<HealthNotify>> inbox(@RequestParam(required = false) String openId,
                                       @RequestParam(required = false) Long caregiverId,
                                       @RequestParam(required = false) Long bindId,
                                       @RequestParam(required = false) Long elderlyUserId) {
        if (openId != null && !openId.isBlank()) {
            if (!validScope(openId, bindId, elderlyUserId)) {
                return R.fail(403, "无权查看其他绑定老人的通知");
            }
            return R.success(scopeNotifies(openId, bindId, elderlyUserId));
        }
        if (caregiverId != null) {
            return R.success(healthNotifyService.inboxByCaregiverId(caregiverId));
        }
        if (elderlyUserId != null) {
            return R.success(healthNotifyService.inboxByElderlyUserId(elderlyUserId));
        }
        return R.fail(400, "请传入 openId / caregiverId / elderlyUserId");
    }

    /** 老人端通知中心：按老人ID拉取其绑定家属/护工的全部通知 */
    @GetMapping("/notify/inbox/elderly/{elderlyUserId}")
    public R<List<HealthNotify>> inboxByElderly(@PathVariable Long elderlyUserId) {
        return R.success(healthNotifyService.inboxByElderlyUserId(elderlyUserId));
    }

    @GetMapping("/notify/{id}")
    public R<HealthNotify> notifyDetail(@PathVariable Long id,
                                        @RequestParam(required = false) String openId,
                                        @RequestParam(required = false) Long bindId) {
        HealthNotify notify = healthNotifyService.getById(id);
        if (notify == null) {
            return R.fail(404, "通知不存在");
        }
        if (openId != null && !openId.isBlank()) {
            if (!validScope(openId, bindId, notify.getElderlyUserId())) {
                return R.fail(403, "无权查看其他绑定老人的通知");
            }
            if (bindId != null && notify.getBindId() != null && !bindId.equals(notify.getBindId())) {
                return R.fail(403, "无权查看其他绑定老人的通知");
            }
        }
        return R.success(notify);
    }

    @PutMapping("/notify/read/{id}")
    public R<Void> markRead(@PathVariable Long id,
                            @RequestParam(required = false) String openId,
                            @RequestParam(required = false) Long bindId) {
        HealthNotify notify = healthNotifyService.getById(id);
        if (notify == null) return R.fail(404, "通知不存在");
        if (openId != null && !openId.isBlank()) {
            if (!validScope(openId, bindId, notify.getElderlyUserId())) {
                return R.fail(403, "无权操作其他绑定老人的通知");
            }
            if (bindId != null && notify.getBindId() != null && !bindId.equals(notify.getBindId())) {
                return R.fail(403, "无权操作其他绑定老人的通知");
            }
        }
        healthNotifyService.markRead(id);
        return R.success("已读");
    }

    /** 按范围清空通知记录（openId / caregiverId / elderlyUserId 至少传一个，防止误删全表） */
    @DeleteMapping("/notify/clear")
    public R<Map<String, Integer>> clear(@RequestParam(required = false) String openId,
                                         @RequestParam(required = false) Long caregiverId,
                                         @RequestParam(required = false) Long bindId,
                                         @RequestParam(required = false) Long elderlyUserId) {
        boolean hasAny = (openId != null && !openId.isBlank()) || caregiverId != null || elderlyUserId != null;
        if (!hasAny) {
            return R.fail(400, "请传入 openId / caregiverId / elderlyUserId");
        }
        // 家属带 bindId 时只清当前绑定的通知，绝不连带清掉其他老人
        if (openId != null && !openId.isBlank() && (bindId != null || elderlyUserId != null)) {
            if (!validScope(openId, bindId, elderlyUserId)) {
                return R.fail(403, "无权删除其他绑定老人的通知");
            }
            int scopedDeleted = 0;
            for (HealthNotify n : scopeNotifies(openId, bindId, elderlyUserId)) {
                scopedDeleted += healthNotifyService.deleteById(n.getId());
            }
            Map<String, Integer> scoped = new HashMap<>();
            scoped.put("deleted", scopedDeleted);
            return R.success("已删除 " + scopedDeleted + " 条记录", scoped);
        }
        int deleted = healthNotifyService.clearByScope(openId, caregiverId, elderlyUserId);
        Map<String, Integer> data = new HashMap<>();
        data.put("deleted", deleted);
        return R.success("已删除 " + deleted + " 条记录", data);
    }

    @GetMapping("/notify/unread")
    public R<Map<String, Integer>> unread(@RequestParam(required = false) String openId,
                                          @RequestParam(required = false) Long caregiverId,
                                          @RequestParam(required = false) Long bindId,
                                          @RequestParam(required = false) Long elderlyUserId) {
        Map<String, Integer> data = new HashMap<>();
        int count = 0;
        if (openId != null && !openId.isBlank()) {
            if (!validScope(openId, bindId, elderlyUserId)) {
                return R.fail(403, "无权查看其他绑定老人的通知");
            }
            if (bindId != null || elderlyUserId != null) {
                count = (int) scopeNotifies(openId, bindId, elderlyUserId).stream()
                        .filter(n -> "unread".equals(n.getStatus())).count();
            } else {
                count = healthNotifyService.countUnreadByOpenId(openId);
            }
        } else if (caregiverId != null) {
            count = healthNotifyService.countUnreadByCaregiverId(caregiverId);
        } else if (elderlyUserId != null) {
            count = healthNotifyService.countUnreadByElderlyUserId(elderlyUserId);
        }
        data.put("count", count);
        return R.success(data);
    }

    /** 老人端通知中心未读数 */
    @GetMapping("/notify/unread/elderly/{elderlyUserId}")
    public R<Map<String, Integer>> unreadByElderly(@PathVariable Long elderlyUserId) {
        Map<String, Integer> data = new HashMap<>();
        data.put("count", healthNotifyService.countUnreadByElderlyUserId(elderlyUserId));
        return R.success(data);
    }
}
