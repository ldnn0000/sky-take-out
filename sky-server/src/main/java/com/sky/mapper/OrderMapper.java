package com.sky.mapper;

import com.github.pagehelper.Page;
import com.sky.dto.GoodsSalesDTO;
import com.sky.dto.OrdersPageQueryDTO;
import com.sky.entity.Orders;
import com.sky.vo.OrderVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Mapper
public interface OrderMapper {
    void insert(Orders order);
    
    Orders getById(Long orderId);

    void updateById(Orders order);

    Integer selectCount(Integer status);

    Page<Orders> page(OrdersPageQueryDTO ordersPageQueryDTO);

    List<Orders> getByStatusAndOrderTimeLT(@Param("status") Integer status,
                                           @Param("orderTime") LocalDateTime orderTime);

    /**
     * 根据订单号查询订单
     * @param orderNumber
     */
    @Select("select * from orders where number = #{orderNumber}")
    Orders getByNumber(String orderNumber);

    int markPaid(@Param("order") Orders order,
                 @Param("pendingStatus") Integer pendingStatus,
                 @Param("unpaidStatus") Integer unpaidStatus);

    /**
     * 根据时间段分组统计每天的营业额
     */
    List<Map<String, Object>> sumAmountGroupByDate(@Param("begin") LocalDateTime begin,
                                                   @Param("end") LocalDateTime end,
                                                   @Param("status") Integer status);


    List<Map<String, Object>> sumOrderGroupByDateAndStatus(@Param("begin") LocalDateTime begin,
                                                            @Param("end") LocalDateTime end,
                                                            @Param("status") Integer status);
    
    List<GoodsSalesDTO> getTopSalesGoods(@Param("begin") LocalDateTime begin,
                                          @Param("end") LocalDateTime end);
    
    Integer countByMap(Map map);

    Double sumByMap(Map map);
}