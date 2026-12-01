package com.sky.service.impl;

import com.alibaba.fastjson.JSONObject;
import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import com.sky.constant.MessageConstant;
import com.sky.context.BaseContext;
import com.sky.dto.*;
import com.sky.entity.*;
import com.sky.exception.AddressBookBusinessException;
import com.sky.exception.OrderBusinessException;
import com.sky.mapper.*;
import com.sky.result.PageResult;
import com.sky.service.OrderService;
import com.sky.utils.WeChatPayUtil;
import com.sky.vo.OrderPaymentVO;
import com.sky.vo.OrderStatisticsVO;
import com.sky.vo.OrderSubmitVO;
import com.sky.vo.OrderVO;
import com.sky.websocket.WebSocketServer;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
@Slf4j
public class OrderServiceImpl implements OrderService {
    @Autowired
    private OrderMapper orderMapper;
    @Autowired
    private OrderDetailMapper orderDetailMapper;
    @Autowired
    private AddressBookMapper addressBookMapper;
    @Autowired
    private ShoppingCartMapper shoppingCartMapper;
    @Autowired
    private UserMapper userMapper;
    @Autowired
    private WeChatPayUtil weChatPayUtil;
    @Autowired
    private WebSocketServer webSocketServer;
    @Value("${sky.payment.mock-enabled:false}")
    private boolean mockPaymentEnabled;

    @Override
    @Transactional
    public OrderSubmitVO submitOrder(OrdersSubmitDTO ordersSubmitDTO) {
        // 判断地址簿是否存在
        AddressBook addressBook = addressBookMapper.getById(ordersSubmitDTO.getAddressBookId());
        if (addressBook == null) {
            throw new AddressBookBusinessException(MessageConstant.ADDRESS_BOOK_IS_NULL);
        }
        // 判断购物车是否为空
        ShoppingCart shoppingCart = new ShoppingCart();
        shoppingCart.setUserId(BaseContext.getCurrentId());
        List<ShoppingCart> shoppingCartList = shoppingCartMapper.list(shoppingCart);
        if (shoppingCartList.isEmpty()) {
            throw new OrderBusinessException(MessageConstant.SHOPPING_CART_IS_NULL);
        }
        // 插入1条订单数据
        Orders order = getOrders(ordersSubmitDTO);
        // 将地址簿信息复制到订单中
        order.setPhone(addressBook.getPhone());
        order.setAddress(addressBook.getDetail());
        order.setUserName(addressBook.getConsignee());
        order.setConsignee(addressBook.getConsignee());

        order.setAmount(ordersSubmitDTO.getAmount());
        orderMapper.insert(order);
        // 插入多条订单详情数据
        List<OrderDetail> orderDetailList = getOrderDetails(shoppingCartList, order);
        orderDetailMapper.insertBatch(orderDetailList);
        // 构建订单提交VO
        OrderSubmitVO orderSubmitVO = new OrderSubmitVO();
        orderSubmitVO.setId(order.getId());
        orderSubmitVO.setOrderNumber(order.getNumber());
        orderSubmitVO.setOrderAmount(order.getAmount());
        orderSubmitVO.setOrderTime(order.getOrderTime());
        return orderSubmitVO;
    }

    @Override
    @Transactional
    public void cancelOrder(OrdersCancelDTO ordersCancelDTO) {
        // 判断订单是否存在
        Orders order = orderMapper.getById(ordersCancelDTO.getId());
        if (order == null) {
            throw new OrderBusinessException(MessageConstant.ORDER_NOT_FOUND);
        }
        // 判断订单状态是否为待支付
        if (!Objects.equals(order.getStatus(), Orders.PENDING_PAYMENT)) {
            throw new OrderBusinessException(MessageConstant.ORDER_STATUS_ERROR);
        }
        // 更新订单状态为已取消
        order.setStatus(Orders.CANCELLED);
        order.setCancelReason(ordersCancelDTO.getCancelReason());
        order.setCancelTime(LocalDateTime.now());
        orderMapper.updateById(order);
    }

    @Override
    public OrderStatisticsVO getOrderStatistics() {
        //查询各个状态的订单数量
        OrderStatisticsVO orderStatisticsVO = new OrderStatisticsVO();
        //待接单数量
        orderStatisticsVO.setToBeConfirmed(orderMapper.selectCount(Orders.TO_BE_CONFIRMED));
        //待派送数量
        orderStatisticsVO.setConfirmed(orderMapper.selectCount(Orders.CONFIRMED));
        //派送中数量
        orderStatisticsVO.setDeliveryInProgress(orderMapper.selectCount(Orders.DELIVERY_IN_PROGRESS));
        return orderStatisticsVO;
    }

    @Override
    @Transactional
    public void completeOrder(Long id) {
        // 判断订单是否存在
        Orders order = orderMapper.getById(id);
        if (order == null) {
            throw new OrderBusinessException(MessageConstant.ORDER_NOT_FOUND);
        }
        // 判断订单状态是否为派送中
        if (!Objects.equals(order.getStatus(), Orders.DELIVERY_IN_PROGRESS)) {
            throw new OrderBusinessException(MessageConstant.ORDER_STATUS_ERROR);
        }
        // 更新订单状态为已完成
        order.setStatus(Orders.COMPLETED);
        order.setDeliveryTime(LocalDateTime.now());
        orderMapper.updateById(order);
    }

    @Override
    public void rejectionOrder(OrdersRejectionDTO ordersRejectionDTO) {
        // 判断订单是否存在
        Orders order = orderMapper.getById(ordersRejectionDTO.getId());
        if (order == null) {
            throw new OrderBusinessException(MessageConstant.ORDER_NOT_FOUND);
        }
        // 判断订单状态是否为待接单
        if (!Objects.equals(order.getStatus(), Orders.TO_BE_CONFIRMED)) {
            throw new OrderBusinessException(MessageConstant.ORDER_STATUS_ERROR);
        }
        // 更新订单状态为已拒绝
        order.setStatus(Orders.CANCELLED);
        order.setRejectionReason(ordersRejectionDTO.getRejectionReason());
        order.setCancelTime(LocalDateTime.now());
        orderMapper.updateById(order);
    }

    @Override
    @Transactional
    public void confirmOrder(OrdersConfirmDTO ordersConfirmDTO) {
        // 判断订单是否存在
        Orders order = orderMapper.getById(ordersConfirmDTO.getId());
        if (order == null) {
            throw new OrderBusinessException(MessageConstant.ORDER_NOT_FOUND);
        }
        // 判断订单状态是否为待接单
        if (!Objects.equals(order.getStatus(), Orders.TO_BE_CONFIRMED)) {
            throw new OrderBusinessException(MessageConstant.ORDER_STATUS_ERROR);
        }
        // 更新订单状态为已接单
        order.setStatus(Orders.CONFIRMED);
        orderMapper.updateById(order);
    }

    @Override
    public OrderVO getOrderDetail(Long id) {
        // 判断订单是否存在
        Orders order = orderMapper.getById(id);
        if (order == null) {
            throw new OrderBusinessException(MessageConstant.ORDER_NOT_FOUND);
        }
        // 构建订单VO
        OrderVO orderVO = new OrderVO();
        BeanUtils.copyProperties(order, orderVO);
        // 构建订单详情
        List<OrderDetail> orderDetailList = orderDetailMapper.getDetailsByOrderId(order.getId());
        orderVO.setOrderDetailList(orderDetailList);
        // 构建订单菜品信息
        orderVO.setOrderDishes(orderDetailList.stream().map(OrderDetail::getName).collect(Collectors.joining("、")));
        return orderVO;
    }

    @Override
    @Transactional
    public void deliveryOrder(Long id) {
        // 判断订单是否存在
        Orders order = orderMapper.getById(id);
        if (order == null) {
            throw new OrderBusinessException(MessageConstant.ORDER_NOT_FOUND);
        }
        // 判断订单状态是否为待派送
        if (!Objects.equals(order.getStatus(), Orders.CONFIRMED)) {
            throw new OrderBusinessException(MessageConstant.ORDER_STATUS_ERROR);
        }
        // 更新订单状态为派送中
        order.setStatus(Orders.DELIVERY_IN_PROGRESS);
        orderMapper.updateById(order);
    }

    @Override
    public PageResult conditionSearch(OrdersPageQueryDTO ordersPageQueryDTO) {
        PageHelper.startPage(ordersPageQueryDTO.getPage(), ordersPageQueryDTO.getPageSize());
        Page<Orders> page = orderMapper.page(ordersPageQueryDTO);
        // 遍历page，构建OrderDishes字段
        List<OrderVO> list = page.getResult().stream()
                .map(order -> {
                    OrderVO orderVO = new OrderVO();
                    BeanUtils.copyProperties(order, orderVO);
                    List<OrderDetail> orderDetailList = orderDetailMapper.getDetailsByOrderId(order.getId());
                    // 构建订单菜品信息
                    orderVO.setOrderDishes(orderDetailList.stream().map(OrderDetail::getName).collect(Collectors.joining("、")));
                    return orderVO;
                }).collect(Collectors.toList());
        PageResult pageResult = new PageResult();
        pageResult.setTotal(page.getTotal());
        pageResult.setRecords(list);
        return pageResult;
    }
    
    @Override
    public PageResult getHistoryOrders(OrdersPageQueryDTO ordersPageQueryDTO) {
        ordersPageQueryDTO.setUserId(BaseContext.getCurrentId());
        PageHelper.startPage(ordersPageQueryDTO.getPage(), ordersPageQueryDTO.getPageSize());
        Page<Orders> page = orderMapper.page(ordersPageQueryDTO);
        // 遍历page，构建OrderDishes字段
        List<OrderVO> list = page.getResult().stream()
                .map(order -> {
                    OrderVO orderVO = new OrderVO();
                    BeanUtils.copyProperties(order, orderVO);
                    List<OrderDetail> orderDetailList = orderDetailMapper.getDetailsByOrderId(order.getId());
                    orderVO.setOrderDetailList(orderDetailList);
                    return orderVO;
                }).collect(Collectors.toList());
        PageResult pageResult = new PageResult();
        pageResult.setTotal(page.getTotal());
        pageResult.setRecords(list);
        return pageResult;
    }
    
    @Override
    @Transactional
    public void repetitionOrder(Long id) {
        // 判断订单是否存在
        Orders order = orderMapper.getById(id);
        if (order == null) {
            throw new OrderBusinessException(MessageConstant.ORDER_NOT_FOUND);
        }

        List<OrderDetail> orderDetailList = orderDetailMapper.getDetailsByOrderId(id);
        // 将订单详情重新回显到购物车
        orderDetailList.forEach(orderDetail -> {
            ShoppingCart cart = new ShoppingCart();
            cart.setUserId(BaseContext.getCurrentId());
            cart.setDishId(orderDetail.getDishId());
            cart.setName(orderDetail.getName());
            cart.setImage(orderDetail.getImage());
            cart.setCreateTime(LocalDateTime.now());
            cart.setSetmealId(orderDetail.getSetmealId());
            cart.setDishFlavor(orderDetail.getDishFlavor());
            cart.setNumber(orderDetail.getNumber());
            cart.setAmount(orderDetail.getAmount());
            shoppingCartMapper.insert(cart);
        });
    }

    /**
     * 订单支付
     *
     * @param ordersPaymentDTO
     * @return
     */
    @Override
    public OrderPaymentVO payment(OrdersPaymentDTO ordersPaymentDTO) throws Exception {
        // 当前登录用户id
        Long userId = BaseContext.getCurrentId();
        User user = userMapper.getUserById(userId);

        //调用微信支付接口，生成预支付交易单
        JSONObject jsonObject = weChatPayUtil.pay(
                ordersPaymentDTO.getOrderNumber(), //商户订单号
                new BigDecimal(0.01), //支付金额，单位 元
                "苍穹外卖订单", //商品描述
                user.getOpenid() //微信用户的openid
        );

        if (jsonObject.getString("code") != null && jsonObject.getString("code").equals("ORDERPAID")) {
            throw new OrderBusinessException("该订单已支付");
        }

        OrderPaymentVO vo = jsonObject.toJavaObject(OrderPaymentVO.class);
        vo.setPackageStr(jsonObject.getString("package"));

        return vo;
    }

    @Override
    public Long mockPayment(String orderNumber) {
        if (!mockPaymentEnabled) {
            throw new OrderBusinessException("模拟支付未启用");
        }

        Long userId = BaseContext.getCurrentId();
        Orders order = orderMapper.getByNumber(orderNumber);
        if (userId == null || order == null || !Objects.equals(order.getUserId(), userId)) {
            throw new OrderBusinessException(MessageConstant.ORDER_NOT_FOUND);
        }
        if (Objects.equals(order.getPayStatus(), Orders.PAID)) {
            return order.getId();
        }

        Orders paidOrder = Orders.builder()
                .id(order.getId())
                .userId(userId)
                .status(Orders.TO_BE_CONFIRMED)
                .payStatus(Orders.PAID)
                .checkoutTime(LocalDateTime.now())
                .build();
        int updated = orderMapper.markPaid(paidOrder, Orders.PENDING_PAYMENT, Orders.UN_PAID);
        if (updated == 0) {
            Orders current = orderMapper.getById(order.getId());
            if (current == null || !Objects.equals(current.getPayStatus(), Orders.PAID)) {
                throw new OrderBusinessException(MessageConstant.ORDER_STATUS_ERROR);
            }
        }
        // 发送订单状态更新消息到WebSocket客户端
        Map<String, Object> map = new HashMap<>();
        map.put("type", 1);
        map.put("orderId", order.getId());
        map.put("content", "订单号：" + orderNumber);
        webSocketServer.sendToAllClient(JSONObject.toJSONString(map));
        return order.getId();
    }

    /**
     * 支付成功，修改订单状态
     *
     * @param outTradeNo
     */
    @Override
    public void paySuccess(String outTradeNo) {

        // 根据订单号查询订单
        Orders ordersDB = orderMapper.getByNumber(outTradeNo);

        // 根据订单id更新订单的状态、支付方式、支付状态、结账时间
        Orders orders = Orders.builder()
                .id(ordersDB.getId())
                .status(Orders.TO_BE_CONFIRMED)
                .payStatus(Orders.PAID)
                .checkoutTime(LocalDateTime.now())
                .packAmount(ordersDB.getPackAmount())
                .tablewareNumber(ordersDB.getTablewareNumber())
                .build();

        orderMapper.updateById(orders);
        // 发送订单状态更新消息到WebSocket客户端
        Map<String, Object> map = new HashMap<>();
        map.put("type",1);
        map.put("orderId", ordersDB.getId());
        map.put("content", "订单号：" + outTradeNo);
        // 转换为JSON字符串
        String json = JSONObject.toJSONString(map);
        // 发送消息到WebSocket客户端
        webSocketServer.sendToAllClient(json);
    }
    
    @Override
    public void reminderOrder(Long id) {
        Orders order = orderMapper.getById(id);
        if (order == null) {
            throw new OrderBusinessException(MessageConstant.ORDER_NOT_FOUND);
        }
        // 发送催单消息到WebSocket客户端
        log.info("催单订单：{}", order);
        Map<String, Object> map = new HashMap<>();
        map.put("type", 2);
        map.put("orderId", id);
        map.put("content", "订单号：" + order.getNumber());
        webSocketServer.sendToAllClient(JSONObject.toJSONString(map));
    }


    private static List<OrderDetail> getOrderDetails(List<ShoppingCart> shoppingCartList, Orders order) {
        List<OrderDetail> orderDetailList = new ArrayList<>();
        for (ShoppingCart cart : shoppingCartList) {
            OrderDetail orderDetail = new OrderDetail();
            orderDetail.setName(cart.getName());
            orderDetail.setImage(cart.getImage());
            orderDetail.setOrderId(order.getId());
            orderDetail.setDishId(cart.getDishId());
            orderDetail.setSetmealId(cart.getSetmealId());
            orderDetail.setDishFlavor(cart.getDishFlavor());
            orderDetail.setNumber(cart.getNumber());
            orderDetail.setAmount(cart.getAmount());
            orderDetailList.add(orderDetail);
        }
        return orderDetailList;
    }

    private static Orders getOrders(OrdersSubmitDTO ordersSubmitDTO) {
        Orders order = new Orders();
        order.setStatus(Orders.PENDING_PAYMENT);
        order.setNumber(String.valueOf(System.currentTimeMillis()));
        order.setUserId(BaseContext.getCurrentId());
        order.setAddressBookId(ordersSubmitDTO.getAddressBookId());
        order.setOrderTime(LocalDateTime.now());
        order.setCheckoutTime(LocalDateTime.now().plusMinutes(15));
        order.setPayMethod(ordersSubmitDTO.getPayMethod());
        order.setPayStatus(Orders.UN_PAID);
        order.setRemark(ordersSubmitDTO.getRemark());
        order.setEstimatedDeliveryTime(ordersSubmitDTO.getEstimatedDeliveryTime());
        order.setDeliveryStatus(ordersSubmitDTO.getDeliveryStatus());
        order.setDeliveryTime(LocalDateTime.now().plusHours(1));
        order.setPackAmount(ordersSubmitDTO.getPackAmount());
        order.setTablewareNumber(ordersSubmitDTO.getTablewareNumber());
        order.setTablewareStatus(ordersSubmitDTO.getTablewareStatus());

        return order;
    }
}
