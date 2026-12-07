package com.example.mcptest;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

@TableName("`order`")
class OrderEntity {
 @TableId(type=IdType.AUTO) public Long id;
 public String orderNo;
}
