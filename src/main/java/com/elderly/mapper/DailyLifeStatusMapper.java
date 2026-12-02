package com.elderly.mapper;

import com.elderly.entity.DailyLifeStatus;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDate;

@Mapper
public interface DailyLifeStatusMapper {

    /** 新增或按 (user_id, status_date) 合并更新，未传的字段保留原值 */
    int upsert(DailyLifeStatus status);

    /** 查老人某天的状态 */
    DailyLifeStatus selectByUserIdAndDate(@Param("userId") Long userId,
                                          @Param("statusDate") LocalDate statusDate);
}
