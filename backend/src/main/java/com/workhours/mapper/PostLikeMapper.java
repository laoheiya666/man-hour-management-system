package com.workhours.mapper;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface PostLikeMapper {

    @Insert("INSERT IGNORE INTO post_likes (post_id, user_id) VALUES (#{postId}, #{userId})")
    int insertIgnore(@Param("postId") Long postId, @Param("userId") Long userId);

    @Delete("DELETE FROM post_likes WHERE post_id = #{postId} AND user_id = #{userId}")
    int delete(@Param("postId") Long postId, @Param("userId") Long userId);

    @Select("SELECT COUNT(*) FROM post_likes WHERE post_id = #{postId} AND user_id = #{userId}")
    int countByPostAndUser(@Param("postId") Long postId, @Param("userId") Long userId);

    @Select("SELECT COUNT(*) FROM post_likes WHERE post_id = #{postId}")
    long countByPost(@Param("postId") Long postId);

    @Select("SELECT COUNT(*) FROM post_likes pl INNER JOIN posts po ON po.id = pl.post_id WHERE po.user_id = #{userId}")
    long countLikesReceivedByUser(@Param("userId") Long userId);

    @Delete("DELETE FROM post_likes WHERE post_id = #{postId}")
    int deleteByPostId(@Param("postId") Long postId);
}
