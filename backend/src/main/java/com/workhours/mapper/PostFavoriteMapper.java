package com.workhours.mapper;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface PostFavoriteMapper {

    @Insert("INSERT IGNORE INTO post_favorites (post_id, user_id) VALUES (#{postId}, #{userId})")
    int insertIgnore(@Param("postId") Long postId, @Param("userId") Long userId);

    @Delete("DELETE FROM post_favorites WHERE post_id = #{postId} AND user_id = #{userId}")
    int delete(@Param("postId") Long postId, @Param("userId") Long userId);

    @Select("SELECT COUNT(*) FROM post_favorites WHERE post_id = #{postId} AND user_id = #{userId}")
    int countByPostAndUser(@Param("postId") Long postId, @Param("userId") Long userId);

    @Select("SELECT COUNT(*) FROM post_favorites WHERE post_id = #{postId}")
    long countByPost(@Param("postId") Long postId);

    @Delete("DELETE FROM post_favorites WHERE post_id = #{postId}")
    int deleteByPostId(@Param("postId") Long postId);

    @Select("SELECT post_id FROM post_favorites WHERE user_id = #{userId} ORDER BY created_at DESC")
    java.util.List<Long> listPostIdsByUser(@Param("userId") Long userId);
}
