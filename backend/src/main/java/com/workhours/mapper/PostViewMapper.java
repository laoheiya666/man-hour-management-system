package com.workhours.mapper;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface PostViewMapper {

    @Insert("INSERT INTO post_views (user_id, post_id, view_count, last_at) VALUES (#{u}, #{p}, 1, NOW()) "
            + "ON DUPLICATE KEY UPDATE view_count = view_count + 1, last_at = NOW()")
    int touch(@Param("u") Long u, @Param("p") Long p);

    @Select("SELECT COUNT(DISTINCT post_id) FROM post_views WHERE user_id = #{u}")
    long countDistinctPostsByUser(@Param("u") Long u);

    @Delete("DELETE FROM post_views WHERE post_id = #{postId}")
    int deleteByPostId(@Param("postId") Long postId);
}
