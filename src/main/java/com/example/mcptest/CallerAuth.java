package com.example.mcptest;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * 调用方身份令牌：HMAC-SHA256(userId, secret)，格式 {@code userId:hexSignature}。
 *
 * <p>用途：订单工具按登录用户做归属过滤，且身份必须来自服务端注入，不允许模型伪造。
 * 直接裸调 MCP 而不带有效签名令牌的请求一律拒绝——枚举订单号的攻击者拿不到有效令牌。
 *
 * <p>生产环境应把 secret 换成 mTLS / OAuth 服务间凭据，本实现是演示环境的等价物。
 */
final class CallerAuth {
 private CallerAuth(){}

 static String sign(long userId,String secret){
  return userId+":"+hmac(String.valueOf(userId),secret);
 }

 /** 校验令牌并返回其中的用户 ID；无效返回 null（fail closed，不区分缺令牌与坏令牌）。 */
 static Long verify(String token,String secret){
  if(token==null||token.isBlank())return null;
  int sep=token.indexOf(':');
  if(sep<=0||sep==token.length()-1)return null;
  String userIdText=token.substring(0,sep);
  String signature=token.substring(sep+1);
  long userId;
  try{userId=Long.parseLong(userIdText);}catch(NumberFormatException e){return null;}
  String expected=hmac(userIdText,secret);
  // 常量时间比较，避免时序侧信道
  return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),signature.getBytes(StandardCharsets.UTF_8))?userId:null;
 }

 private static String hmac(String data,String secret){
  try{
   Mac mac=Mac.getInstance("HmacSHA256");
   mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8),"HmacSHA256"));
   byte[] digest=mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
   StringBuilder hex=new StringBuilder(digest.length*2);
   for(byte b:digest){hex.append(Character.forDigit((b>>4)&0xF,16)).append(Character.forDigit(b&0xF,16));}
   return hex.toString();
  }catch(Exception e){throw new IllegalStateException("HMAC unavailable",e);}
 }
}
