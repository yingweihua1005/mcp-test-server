package com.example.mcptest;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;

@Service
class OrderLookupService {
 record Logistics(String carrier,String trackingNo,String status,String estimatedDelivery,String signedBy,List<OrderMapper.EventRow> events) {}
 record OrderView(boolean simulated,String orderNo,String placedAt,String orderStatus,String currency,List<OrderMapper.ProductRow> products,int freightCents,int totalCents,String recipient,String maskedPhone,String destination,Logistics logistics) {}
 record OrderSummary(String orderNo,String orderStatus,String placedAt,int totalCents,String recipient,String destination) {}
 private final OrderMapper orders;
 OrderLookupService(OrderMapper orders){this.orders=orders;}

 /** 按调用方用户做归属过滤查单；order_no 存在但不属于该用户时与不存在同样返回 null（不泄露存在性）。 */
 @Transactional(readOnly=true) OrderView find(String orderNo,long userId){
  var row=orders.findByOrderNoForUser(orderNo,userId);
  if(row==null)return null;
  return new OrderView(true,row.orderNo(),row.placedAt(),row.orderStatus(),row.currency(),orders.products(row.id()),row.freightCents(),row.totalCents(),row.recipient(),row.maskedPhone(),row.destination(),
   new Logistics(row.carrier(),row.trackingNo(),row.logisticsStatus(),row.estimatedDelivery(),row.signedBy(),orders.events(row.id())));
 }

 /** 当前用户名下订单列表（无需订单号），最多 50 条，按下单时间倒序。 */
 @Transactional(readOnly=true) List<OrderSummary> listFor(long userId){
  return orders.listByCustomer(userId).stream()
   .map(r->new OrderSummary(r.orderNo(),r.orderStatus(),r.placedAt(),r.totalCents(),r.recipient(),r.destination()))
   .toList();
 }
}
