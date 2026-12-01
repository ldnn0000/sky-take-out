package com.sky.mapper;

import com.sky.entity.User;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.session.SqlSession;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Mapper
public interface UserMapper {
    @Select("select * from user where openid = #{openid}")
    User getUserByOpenid(String openid);
    
    void insertUser(User user);

    User getUserById(Long currentId);

    /**
     * 统计指定时间之前注册的用户总数(累加基数)
     */
    Long countByCreateTimeLT(@Param("createTime") LocalDateTime createTime);

    List<Map<String, Object>> sumUserGroupByDate(LocalDateTime beginTime, LocalDateTime endTime);

    Integer countByMap(Map map);
}