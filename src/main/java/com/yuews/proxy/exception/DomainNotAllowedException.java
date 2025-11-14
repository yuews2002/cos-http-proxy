package com.yuews.proxy.exception;

/**
 * 域名不允许访问异常，用于表示请求的域名不在允许列表中
 */
public class DomainNotAllowedException extends ProxyException {
    private final String domain;

    /**
     * 构造函数
     * 
     * @param domain 不允许访问的域名
     */
    public DomainNotAllowedException(String domain) {
        super("域名不允许访问: " + domain, 403, true); // Forbidden
        this.domain = domain;
    }

    /**
     * 获取不允许访问的域名
     */
    public String getDomain() {
        return domain;
    }
}
