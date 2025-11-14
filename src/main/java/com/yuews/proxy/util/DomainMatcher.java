package com.yuews.proxy.util;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * 域名匹配器
 * 提供高效的域名白名单和通配符匹配功能
 */
public class DomainMatcher {
    private static final Logger logger = LoggerFactory.getLogger(DomainMatcher.class);
    
    // 域名模式列表
    private final List<Pattern> patterns = new ArrayList<>();
    // 精确域名列表（用于快速匹配）
    private final List<String> exactDomains = new ArrayList<>();

    /**
     * 构造函数
     * @param domainPatterns 域名模式列表
     */
    public DomainMatcher(List<String> domainPatterns) {
        if (domainPatterns != null) {
            initializePatterns(domainPatterns);
        }
    }

    /**
     * 初始化域名模式
     * @param domainPatterns 域名模式列表
     */
    private void initializePatterns(List<String> domainPatterns) {
        for (String pattern : domainPatterns) {
            if (pattern == null || pattern.trim().isEmpty()) {
                continue;
            }
            
            String trimmedPattern = pattern.trim();
            
            // 检查是否为精确域名（不包含通配符）
            if (!trimmedPattern.contains("*") && !trimmedPattern.contains("?")) {
                exactDomains.add(trimmedPattern);
                logger.debug("Added exact domain: {}", trimmedPattern);
            } else {
                // 转换为正则表达式并编译
                try {
                    String regex = convertWildcardToRegex(trimmedPattern);
                    patterns.add(Pattern.compile(regex));
                    logger.debug("Added wildcard pattern: {} (converted to regex: {})", trimmedPattern, regex);
                } catch (PatternSyntaxException e) {
                    logger.error("Invalid domain pattern: {} - {}", trimmedPattern, e.getMessage());
                }
            }
        }
    }

    /**
     * 将通配符域名转换为正则表达式
     * @param wildcard 通配符域名（如：*.example.com）
     * @return 对应的正则表达式
     */
    public static String convertWildcardToRegex(String wildcard) {
        // 转义特殊字符，然后将 * 替换为 .*，将 ? 替换为 .
        return "^" + wildcard
                .replace("\\", "\\\\")
                .replace(".", "\\.")
                .replace("^", "\\^")
                .replace("$", "\\$")
                .replace("[", "\\[")
                .replace("]", "\\]")
                .replace("|", "\\|")
                .replace("(", "\\(")
                .replace(")", "\\)")
                .replace("+", "\\+")
                .replace("{", "\\{")
                .replace("}", "\\}")
                .replace("*", ".*")
                .replace("?", ".") + "$";
    }

    /**
     * 检查域名是否匹配白名单
     * @param domain 域名（可能包含端口号）
     * @return 是否匹配
     */
    public boolean matches(String domain) {
        if (domain == null || domain.trim().isEmpty()) {
            return false;
        }

        // 移除端口号（如果有）
        String cleanDomain = removePort(domain.trim());
        
        // 先检查精确匹配（性能更优）
        if (exactDomains.contains(cleanDomain)) {
            return true;
        }
        
        // 然后检查通配符匹配
        for (Pattern pattern : patterns) {
            if (pattern.matcher(cleanDomain).matches()) {
                return true;
            }
        }
        
        return false;
    }

    /**
     * 移除域名中的端口号
     * @param domainWithPort 可能包含端口号的域名
     * @return 清理后的域名
     */
    private String removePort(String domainWithPort) {
        int colonIndex = domainWithPort.indexOf(':');
        if (colonIndex > 0) {
            // 检查冒号后面是否是数字（端口号）
            String potentialPort = domainWithPort.substring(colonIndex + 1);
            if (potentialPort.matches("\\d+")) {
                return domainWithPort.substring(0, colonIndex);
            }
        }
        return domainWithPort;
    }

    /**
     * 添加新的域名模式
     * @param pattern 域名模式
     * @return 是否添加成功
     */
    public boolean addPattern(String pattern) {
        if (pattern == null || pattern.trim().isEmpty()) {
            return false;
        }
        
        String trimmedPattern = pattern.trim();
        
        // 检查是否已经存在
        if (exactDomains.contains(trimmedPattern)) {
            return false;
        }
        
        // 检查是否为精确域名
        if (!trimmedPattern.contains("*") && !trimmedPattern.contains("?")) {
            exactDomains.add(trimmedPattern);
            logger.debug("Added exact domain: {}", trimmedPattern);
            return true;
        }
        
        // 尝试添加通配符模式
        try {
            String regex = convertWildcardToRegex(trimmedPattern);
            Pattern compiledPattern = Pattern.compile(regex);
            patterns.add(compiledPattern);
            logger.debug("Added wildcard pattern: {} (converted to regex: {})", trimmedPattern, regex);
            return true;
        } catch (PatternSyntaxException e) {
            logger.error("Invalid domain pattern: {} - {}", trimmedPattern, e.getMessage());
            return false;
        }
    }

    /**
     * 移除域名模式
     * @param pattern 域名模式
     * @return 是否移除成功
     */
    public boolean removePattern(String pattern) {
        if (pattern == null || pattern.trim().isEmpty()) {
            return false;
        }
        
        String trimmedPattern = pattern.trim();
        
        // 先尝试从精确域名列表移除
        if (exactDomains.remove(trimmedPattern)) {
            logger.debug("Removed exact domain: {}", trimmedPattern);
            return true;
        }
        
        // 然后尝试从通配符模式列表移除
        String regex = convertWildcardToRegex(trimmedPattern);
        for (Pattern compiledPattern : new ArrayList<>(patterns)) {
            if (compiledPattern.pattern().equals(regex)) {
                patterns.remove(compiledPattern);
                logger.debug("Removed wildcard pattern: {}", trimmedPattern);
                return true;
            }
        }
        
        return false;
    }

    /**
     * 获取匹配器中的模式数量
     * @return 模式数量
     */
    public int getPatternCount() {
        return exactDomains.size() + patterns.size();
    }

    /**
     * 清空所有模式
     */
    public void clear() {
        exactDomains.clear();
        patterns.clear();
        logger.debug("Cleared all domain patterns");
    }
}