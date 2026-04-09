package com.workhours.mapper;

import com.workhours.dto.AnnouncementUserReadRow;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface UserAnnouncementReadMapper {

    @Insert("INSERT INTO user_announcement_reads (user_id, announcement_id, read_at, view_count, last_view_at) "
            + "VALUES (#{userId}, #{annId}, NOW(), 1, NOW()) "
            + "ON DUPLICATE KEY UPDATE view_count = IFNULL(view_count,0) + 1, last_view_at = NOW()")
    int recordView(@Param("userId") Long userId, @Param("annId") Long annId);

    @Insert("INSERT INTO user_announcement_reads (user_id, announcement_id, read_at, view_count, last_view_at, confirmed_at) "
            + "VALUES (#{userId}, #{annId}, NOW(), 1, NOW(), NOW()) "
            + "ON DUPLICATE KEY UPDATE read_at = NOW(), confirmed_at = NOW(), "
            + "view_count = IFNULL(view_count,0) + 1, last_view_at = NOW()")
    int confirmRead(@Param("userId") Long userId, @Param("annId") Long annId);

    @Select("SELECT read_at AS readAt, view_count AS viewCount, last_view_at AS lastViewAt, confirmed_at AS confirmedAt "
            + "FROM user_announcement_reads WHERE user_id = #{userId} AND announcement_id = #{annId}")
    AnnouncementUserReadRow selectState(@Param("userId") Long userId, @Param("annId") Long annId);

    /** 公告仍为「必读」且内容/设置被更新时，清空全员阅读进度以便再次弹窗拦截 */
    @Delete("DELETE FROM user_announcement_reads WHERE announcement_id = #{annId}")
    int deleteByAnnouncementId(@Param("annId") Long annId);
}
