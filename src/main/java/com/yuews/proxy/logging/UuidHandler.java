package com.yuews.proxy.logging;

import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.util.AttributeKey;
import org.slf4j.MDC;

public class UuidHandler extends ChannelInboundHandlerAdapter {
    @Override
    public void channelActive(ChannelHandlerContext ctx) throws Exception {
        // 为新连接生成UUID并放入MDC
        String TID =  Long.toString(System.currentTimeMillis() % 100000000L);;
        MDC.put("TID", TID);
        
        // 可以将UUID保存到Channel属性中供后续使用
        ctx.channel().attr(AttributeKey.valueOf("TID")).set(TID);
        
        super.channelActive(ctx);
    }
    
    @Override
    public void channelRead(ChannelHandlerContext ctx, Object msg) throws Exception {
        try {
            // 确保每次读取都有正确的MDC上下文
            String TID = (String) ctx.channel().attr(AttributeKey.valueOf("TID")).get();
            MDC.put("TID", TID);
            
            super.channelRead(ctx, msg);
        } finally {
            // 清理MDC避免内存泄漏
            MDC.clear();
        }
    }
    
    @Override
    public void channelInactive(ChannelHandlerContext ctx) throws Exception {
        // 连接断开时清理资源
        MDC.remove("TID");
        super.channelInactive(ctx);
    }
}
