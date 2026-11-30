package com.sky.task;

import com.sky.entity.Orders;
import com.sky.mapper.OrderMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

@Component
@Slf4j
public class OrderTask {
    @Autowired
    private OrderMapper orderMapper;
    // 每分钟执行一次处理超时订单的方法
    @Scheduled(cron = "0 * * * * ?")
    public void processTimeOutOrder() {
        List<Orders> orders = orderMapper.getByStatusAndOrderTimeLT(Orders.UN_PAID, LocalDateTime.now().plusMinutes(-15));
        // 处理超时订单,将状态改为已取消
        for (Orders order : orders) {
            order.setStatus(Orders.CANCELLED);
            orderMapper.updateById(order);
        }
        log.info("处理超时订单，共{}条", orders.size());
    }
    // 每天凌晨1点执行一次处理已支付订单的方法
    @Scheduled(cron = "0 0 1 * * ?")
    public void processDeliveryOrder() {
        List<Orders> orders = orderMapper.getByStatusAndOrderTimeLT(Orders.PAID, LocalDateTime.now().plusMinutes(-60));
        // 处理已支付订单,将状态改为已完成
        for (Orders order : orders) {
            order.setStatus(Orders.COMPLETED);
            orderMapper.updateById(order);
        }
        log.info("处理已支付订单，共{}条", orders.size());
    }
}
