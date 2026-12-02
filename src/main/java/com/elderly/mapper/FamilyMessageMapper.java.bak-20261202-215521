package com.elderly.mapper;

import com.elderly.entity.FamilyMessage;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface FamilyMessageMapper {

    int insert(FamilyMessage message);

    /** 当前绑定下最近的留言（倒序） */
    List<FamilyMessage> selectRecent(@Param("bindId") Long bindId,
                                     @Param("elderlyUserId") Long elderlyUserId,
                                     @Param("limit") int limit);

    /** 老人端按老人ID看全部留言（不按绑定隔离，仅本人可见） */
    List<FamilyMessage> selectRecentByElder(@Param("elderlyUserId") Long elderlyUserId,
                                            @Param("limit") int limit);

    /** 老人端标记已读/已听 */
    int markRead(@Param("id") Long id,
                 @Param("bindId") Long bindId,
                 @Param("elderlyUserId") Long elderlyUserId);
}
