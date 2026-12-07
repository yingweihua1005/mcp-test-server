package com.example.mcptest;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import java.util.List;

@Mapper
interface OrderMapper extends BaseMapper<OrderEntity> {
 record OrderRow(Long id,String orderNo,Long customerUserId,String placedAt,String orderStatus,String currency,Integer freightCents,Integer totalCents,String recipient,String maskedPhone,String destination,String carrier,String trackingNo,String logisticsStatus,String estimatedDelivery,String signedBy) {}
 record ProductRow(String sku,String name,String specification,Integer quantity,Integer unitPriceCents,Integer subtotalCents) {}
 record EventRow(String time,String location,String status,String description) {}
 record OrderSummaryRow(String orderNo,String orderStatus,String placedAt,Integer totalCents,String recipient,String destination) {}

 // 归属过滤在 SQL 里完成：order_no 与 customer_user_id 同时命中才返回，杜绝越权读取
 @Select("SELECT id,order_no AS orderNo,customer_user_id AS customerUserId,DATE_FORMAT(placed_at,'%Y-%m-%d %H:%i:%s') AS placedAt,order_status AS orderStatus,currency,freight_cents AS freightCents,total_cents AS totalCents,recipient,masked_phone AS maskedPhone,destination,carrier,tracking_no AS trackingNo,logistics_status AS logisticsStatus,DATE_FORMAT(estimated_delivery,'%Y-%m-%d %H:%i:%s') AS estimatedDelivery,signed_by AS signedBy FROM `order` WHERE order_no=#{orderNo} AND customer_user_id=#{userId}") OrderRow findByOrderNoForUser(String orderNo,long userId);
 @Select("SELECT order_no AS orderNo,order_status AS orderStatus,DATE_FORMAT(placed_at,'%Y-%m-%d %H:%i:%s') AS placedAt,total_cents AS totalCents,recipient,destination FROM `order` WHERE customer_user_id=#{userId} ORDER BY placed_at DESC,id DESC LIMIT 50") List<OrderSummaryRow> listByCustomer(long userId);
 @Select("SELECT p.sku,p.name,p.specification,i.quantity,i.unit_price_cents AS unitPriceCents,i.subtotal_cents AS subtotalCents FROM order_item i JOIN product p ON p.id=i.product_id WHERE i.order_id=#{orderId} ORDER BY p.id") List<ProductRow> products(long orderId);
 @Select("SELECT DATE_FORMAT(event_time,'%Y-%m-%d %H:%i:%s') AS time,location,status,description FROM order_logistics_event WHERE order_id=#{orderId} ORDER BY event_time,id") List<EventRow> events(long orderId);
}
