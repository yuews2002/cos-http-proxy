package com.yuews.proxy.pool;

import io.netty.util.AttributeKey;

public class ConnectionAttributes {
    public static final AttributeKey<Long> LAST_ACTIVE_TIME = AttributeKey.newInstance("lastActiveTime");
    public static final AttributeKey<Boolean> FROM_POOL = AttributeKey.newInstance("fromPool");
    public static final AttributeKey<Integer> REUSE_COUNT = AttributeKey.newInstance("reuseCount");
}
