package com.sky.service.impl;

import com.sky.dto.GoodsSalesDTO;
import com.sky.entity.Orders;
import com.sky.mapper.OrderMapper;
import com.sky.mapper.UserMapper;
import com.sky.service.ReportService;
import com.sky.vo.OrderReportVO;
import com.sky.vo.SalesTop10ReportVO;
import com.sky.vo.TurnoverReportVO;
import com.sky.vo.UserReportVO;
import org.apache.commons.lang.StringUtils;
import org.apache.commons.lang3.tuple.Pair;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class ReportServiceImpl implements ReportService {
    @Autowired
    private OrderMapper orderMapper;
    @Autowired
    private UserMapper userMapper;

    @Override
    public TurnoverReportVO getTurnoverReport(LocalDate begin, LocalDate end) {
        List<LocalDate> dateList = new ArrayList<>();
        // 将begin到end之间的日期(包含end)添加到dateList中
        for (LocalDate date = begin; !date.isAfter(end); date = date.plusDays(1)) {
            dateList.add(date);
        }

        // 一次查询返回时间段内每天的营业额, 日期 -> 营业额
        LocalDateTime beginTime = LocalDateTime.of(begin, LocalTime.MIN);
        LocalDateTime endTime = LocalDateTime.of(end, LocalTime.MAX);
        List<Map<String, Object>> dataList =
                orderMapper.sumAmountGroupByDate(beginTime, endTime, Orders.COMPLETED);

        Map<LocalDate, Double> turnoverMap = new HashMap<>();
        for (Map<String, Object> data : dataList) {
            LocalDate date = LocalDate.parse((String) data.get("orderdate"));
            Double turnover = ((Number) data.get("turnover")).doubleValue();
            turnoverMap.put(date, turnover);
        }

        // 按日期列表逐日取值, 没有订单的日期营业额记为0
        List<Double> turnoverList = new ArrayList<>();
        for (LocalDate date : dateList) {
            turnoverList.add(turnoverMap.getOrDefault(date, 0.0));
        }

        String dateListStr = StringUtils.join(dateList, ',');
        String turnoverListStr = StringUtils.join(turnoverList, ',');

        return new TurnoverReportVO(dateListStr, turnoverListStr);
    }

    @Override
    public UserReportVO getUserReport(LocalDate begin, LocalDate end) {
        List<LocalDate> dateList = new ArrayList<>();
        // 将begin到end之间的日期(包含end)添加到dateList中
        for (LocalDate date = begin; !date.isAfter(end); date = date.plusDays(1)) {
            dateList.add(date);
        }

        LocalDateTime beginTime = LocalDateTime.of(begin, LocalTime.MIN);
        LocalDateTime endTime = LocalDateTime.of(end, LocalTime.MAX);

        // 查询1: begin之前的累计用户总数, 作为本次统计的累加基数
        Long baseCount = userMapper.countByCreateTimeLT(beginTime);

        // 查询2: 时间段内每天的用户增量, 日期 -> 用户增加量
        List<Map<String, Object>> dataList =
                userMapper.sumUserGroupByDate(beginTime, endTime);
        Map<LocalDate, Integer> newUserMap = new HashMap<>();
        for (Map<String, Object> data : dataList) {
            LocalDate date = LocalDate.parse((String) data.get("createDate"));
            Integer count = ((Number) data.get("user_count")).intValue();
            newUserMap.put(date, count);
        }

        // 逐天累加: 每天总用户数 = 之前累计 + 当天增量
        List<Integer> newUserList = new ArrayList<>();
        List<Long> totalUserList = new ArrayList<>();
        long total = baseCount;
        for (LocalDate date : dateList) {
            int increment = newUserMap.getOrDefault(date, 0);
            newUserList.add(increment);
            total += increment;
            totalUserList.add(total);
        }

        String dateListStr = StringUtils.join(dateList, ',');
        String newUserListStr = StringUtils.join(newUserList, ',');
        String totalUserListStr = StringUtils.join(totalUserList, ',');

        return new UserReportVO(dateListStr, totalUserListStr, newUserListStr);
    }
    
    @Override
    public OrderReportVO getOrderReport(LocalDate begin, LocalDate end) {
        List<LocalDate> dateList = new ArrayList<>();
        // 将begin到end之间的日期(包含end)添加到dateList中
        for (LocalDate date = begin; !date.isAfter(end); date = date.plusDays(1)) {
            dateList.add(date);
        }
        String dateListStr = StringUtils.join(dateList, ',');
        Pair<String, Integer> orderListPair = getOrderList(begin, end,null, dateList);
        Pair<String, Integer> validOrderListPair = getOrderList(begin, end,Orders.COMPLETED, dateList);
        Integer totalOrderCount = orderListPair.getValue();
        Integer validOrderCount = validOrderListPair.getValue();
        
        return OrderReportVO.builder()
                .dateList(dateListStr)
                .orderCountList(orderListPair.getKey())
                .validOrderCountList(validOrderListPair.getKey())
                .totalOrderCount(totalOrderCount)
                .validOrderCount(validOrderCount)
                .orderCompletionRate(totalOrderCount.doubleValue() > 0 ? validOrderCount.doubleValue() / totalOrderCount.doubleValue() : 0.0)
                .build();
    }
    
    @Override
    public SalesTop10ReportVO getTop10Orders(LocalDate begin, LocalDate end) {
        LocalDateTime beginTime = LocalDateTime.of(begin, LocalTime.MIN);
        LocalDateTime endTime = LocalDateTime.of(end, LocalTime.MAX);
        List<GoodsSalesDTO> goodsSalesDTOList = orderMapper.getTopSalesGoods(beginTime, endTime);
        String nameList = StringUtils.join(goodsSalesDTOList.stream().map(GoodsSalesDTO::getName).collect(Collectors.toList()), ',');
        String numberList = StringUtils.join(goodsSalesDTOList.stream().map(GoodsSalesDTO::getNumber).collect(Collectors.toList()), ',');
        return SalesTop10ReportVO.builder()
                .nameList(nameList)
                .numberList(numberList)
                .build();
    }
    
    private Pair<String, Integer> getOrderList(LocalDate begin, LocalDate end, Integer status, List<LocalDate> dateList) {
        // 查询1: 时间段内每天的订单数, 日期 -> 订单数
        LocalDateTime beginTime = LocalDateTime.of(begin, LocalTime.MIN);
        LocalDateTime endTime = LocalDateTime.of(end, LocalTime.MAX);
        List<Map<String, Object>> dataList =
                orderMapper.sumOrderGroupByDateAndStatus(beginTime, endTime, status);
        Map<LocalDate, Integer> orderMap = new HashMap<>();
        for (Map<String, Object> data : dataList) {
            LocalDate date = LocalDate.parse((String) data.get("orderdate"));
            Integer count = ((Number) data.get("order_count")).intValue();
            orderMap.put(date, count);
        }

        // 按日期列表逐日取值, 没有订单的日期订单数记为0
        List<Integer> orderList = new ArrayList<>();
        Integer totalOrderCount = 0;
        for (LocalDate date : dateList) {
            orderList.add(orderMap.getOrDefault(date, 0));
            totalOrderCount += orderMap.getOrDefault(date, 0);
        }
        return Pair.of(StringUtils.join(orderList, ','), totalOrderCount);
    }
}
