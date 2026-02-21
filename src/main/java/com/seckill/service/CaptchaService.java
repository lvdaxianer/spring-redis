package com.seckill.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

/**
 * 验证码服务
 * 使用Redis存储验证码，实现短信验证码、图形验证码等功能
 * @author lvdaxianer
 * @date 2024
 */
@Service
public class CaptchaService {

    private static final Logger logger = LoggerFactory.getLogger(CaptchaService.class);

    private static final String CAPTCHA_KEY = "captcha:";
    private static final String CAPTCHA_COUNT_KEY = "captcha:count:";
    
    private static final int CAPTCHA_LENGTH = 6;
    private static final int CAPTCHA_EXPIRE = 300; // 5分钟
    private static final int MAX_CAPTCHA_COUNT = 5; // 每个IP每天最多获取5次

    @Autowired
    private RedisTemplate<String, Object> redisTemplate;

    private final ConcurrentHashMap<String, Object> ipLocks = new ConcurrentHashMap<>();

    /**
     * 生成短信验证码
     * 
     * 原理：
     * 1. 使用IP分段锁保证同一IP串行执行
     * 2. 生成6位随机数字验证码
     * 3. 存储到Redis，设置过期时间
     * 4. 限制每个IP每天获取次数，防止被刷
     * 
     * @param phone 手机号
     * @param ip 客户端IP
     * @return 验证码（测试环境返回，生产环境应该发送短信）
     * 
     * 代码位置: 本文件
     */
    public String generateSmsCaptcha(String phone, String ip) {
        // 获取当前IP的锁对象，实现分段锁
        Object lock = ipLocks.computeIfAbsent(ip, k -> new Object());
        
        synchronized (lock) {
            // 检查获取次数限制
            if (!checkCaptchaCount(ip)) {
                logger.warn("验证码获取次数超限, ip: {}", ip);
                return null;
            }

            // 生成6位数字验证码
            String captcha = generateCaptcha(CAPTCHA_LENGTH);
            
            // 存储验证码
            String key = CAPTCHA_KEY + "sms:" + phone;
            redisTemplate.opsForValue().set(key, captcha, CAPTCHA_EXPIRE, TimeUnit.SECONDS);
            
            // 更新获取次数
            incrementCaptchaCount(ip);
            
            // 记录日志（生产环境应该调用短信发送接口）
            logger.info("短信验证码已生成, phone: {}, captcha: {}", phone, captcha);
            
            // 测试环境返回验证码
            return captcha;
        }
    }

    /**
     * 验证短信验证码
     * 
     * @param phone 手机号
     * @param captcha 用户输入的验证码
     * @return 是否验证成功
     * 
     * 代码位置: 本文件
     */
    public boolean verifySmsCaptcha(String phone, String captcha) {
        String key = CAPTCHA_KEY + "sms:" + phone;
        String cachedCaptcha = (String) redisTemplate.opsForValue().get(key);
        
        if (cachedCaptcha == null) {
            logger.warn("验证码已过期或不存在, phone: {}", phone);
            return false;
        }
        
        if (cachedCaptcha.equals(captcha)) {
            // 验证成功后删除验证码
            redisTemplate.delete(key);
            logger.info("短信验证码验证成功, phone: {}", phone);
            return true;
        }
        
        logger.warn("短信验证码错误, phone: {}, input: {}, cached: {}", phone, captcha, cachedCaptcha);
        return false;
    }

    /**
     * 生成图形验证码
     * 
     * 原理：
     * 1. 生成4位随机字符
     * 2. 存储到Redis，返回验证码ID
     * 3. 前端根据ID获取图形
     * 
     * @param sessionId 会话ID
     * @return 验证码ID（前端用这个ID获取图形验证码）
     * 
     * 代码位置: 本文件
     */
    public String generateGraphicCaptcha(String sessionId) {
        // 生成4位随机字符（数字+字母）
        String captcha = generateCaptcha(4, false);
        
        // 生成验证码ID
        String captchaId = java.util.UUID.randomUUID().toString().replace("-", "");
        
        // 存储验证码
        String key = CAPTCHA_KEY + "graphic:" + captchaId;
        redisTemplate.opsForValue().set(key, captcha.toLowerCase(), CAPTCHA_EXPIRE, TimeUnit.SECONDS);
        
        logger.debug("图形验证码已生成, sessionId: {}, captchaId: {}", sessionId, captchaId);
        
        return captchaId;
    }

    /**
     * 验证图形验证码
     * 
     * @param captchaId 验证码ID
     * @param captcha 用户输入的验证码
     * @return 是否验证成功
     * 
     * 代码位置: 本文件
     */
    public boolean verifyGraphicCaptcha(String captchaId, String captcha) {
        String key = CAPTCHA_KEY + "graphic:" + captchaId;
        String cachedCaptcha = (String) redisTemplate.opsForValue().get(key);
        
        if (cachedCaptcha == null) {
            logger.warn("图形验证码已过期或不存在, captchaId: {}", captchaId);
            return false;
        }
        
        if (cachedCaptcha.equalsIgnoreCase(captcha)) {
            // 验证成功后删除验证码
            redisTemplate.delete(key);
            return true;
        }
        
        return false;
    }

    /**
     * 检查验证码获取次数
     * 
     * @param ip 客户端IP
     * @return 是否还有次数
     * 
     * 代码位置: 本文件
     */
    private boolean checkCaptchaCount(String ip) {
        String key = CAPTCHA_COUNT_KEY + ip;
        Object value = redisTemplate.opsForValue().get(key);
        
        if (value == null) {
            return true;
        }
        
        int count = Integer.parseInt(value.toString());
        return count < MAX_CAPTCHA_COUNT;
    }

    /**
     * 增加验证码获取次数
     * 
     * @param ip 客户端IP
     * 
     * 代码位置: 本文件
     */
    private void incrementCaptchaCount(String ip) {
        String key = CAPTCHA_COUNT_KEY + ip;
        Long count = redisTemplate.opsForValue().increment(key);
        
        if (count != null && count == 1) {
            // 首次获取，设置当天过期
            redisTemplate.expire(key, getRemainingSeconds(), TimeUnit.SECONDS);
        }
    }

    /**
     * 获取当天剩余秒数
     * 
     * @return 剩余秒数
     * 
     * 代码位置: 本文件
     */
    private long getRemainingSeconds() {
        java.time.LocalDateTime now = java.time.LocalDateTime.now();
        java.time.LocalDateTime endOfDay = now.toLocalDate().atTime(23, 59, 59);
        return java.time.Duration.between(now, endOfDay).getSeconds();
    }

    /**
     * 生成随机验证码
     * 
     * @param length 验证码长度
     * @return 验证码
     * 
     * 代码位置: 本文件
     */
    private String generateCaptcha(int length) {
        return generateCaptcha(length, true);
    }

    /**
     * 生成随机验证码
     * 
     * @param length 验证码长度
     * @param onlyNumber 是否只包含数字
     * @return 验证码
     * 
     * 代码位置: 本文件
     */
    private String generateCaptcha(int length, boolean onlyNumber) {
        StringBuilder captcha = new StringBuilder();
        
        for (int i = 0; i < length; i++) {
            if (onlyNumber) {
                captcha.append(ThreadLocalRandom.current().nextInt(10));
            } else {
                // 数字+字母
                String chars = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ";
                captcha.append(chars.charAt(ThreadLocalRandom.current().nextInt(chars.length())));
            }
        }
        
        return captcha.toString();
    }
}
