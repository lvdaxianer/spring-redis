package com.seckill.controller;

import com.seckill.service.RateLimitService;
import com.seckill.service.SeckillService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.web.bind.annotation.*;

import java.util.concurrent.TimeUnit;

/**
 * 秒杀控制器
 * @author lvdaxianer
 * @date 2024
 */
@RestController
@RequestMapping("/seckill")
public class SeckillController {

    @Autowired
    private SeckillService seckillService;

    @Autowired
    private RateLimitService rateLimitService;

    @Autowired
    private RedisTemplate<String, Object> redisTemplate;

    /**
     * 防重复提交token key前缀
     */
    private static final String SUBMIT_TOKEN_KEY = "seckill:submit:token:";

    /**
     * 限流配置：每个用户每秒最多10次请求
     */
    private static final int MAX_REQUESTS_PER_SECOND = 10;

    @GetMapping("/list")
    public Object list() {
        return seckillService.getSeckillGoodsList();
    }

    @GetMapping("/detail/{goodsId}")
    public Object detail(@PathVariable Long goodsId) {
        return seckillService.getGoodsDetail(goodsId);
    }

    /**
     * 获取防重复提交token
     */
    @GetMapping("/token/{goodsId}")
    public Result<String> getSubmitToken(@PathVariable Long goodsId, @RequestParam Long userId) {
        String token = java.util.UUID.randomUUID().toString();
        String tokenKey = SUBMIT_TOKEN_KEY + userId + ":" + goodsId;
        redisTemplate.opsForValue().set(tokenKey, token, 30, TimeUnit.SECONDS);
        return Result.success(token);
    }

    @PostMapping("/{goodsId}")
    public Result<Long> seckill(
            @PathVariable Long goodsId, 
            @RequestParam Long userId,
            @RequestParam(required = false) String token,
            HttpServletRequest request) {
        
        // 1. 限流检查 - 基于IP
        String ip = getClientIp(request);
        if (!rateLimitService.tryAcquireByIp(ip, MAX_REQUESTS_PER_SECOND, 1)) {
            return Result.error(429, "请求过于频繁，请稍后重试");
        }
        
        // 2. 限流检查 - 基于用户
        if (!rateLimitService.tryAcquireByUser(userId, MAX_REQUESTS_PER_SECOND * 2, 1)) {
            return Result.error(429, "请求过于频繁，请稍后重试");
        }
        
        // 3. 防重复提交检查
        if (token != null && !token.isEmpty()) {
            String tokenKey = SUBMIT_TOKEN_KEY + userId + ":" + goodsId;
            Object savedToken = redisTemplate.opsForValue().getAndDelete(tokenKey);
            if (savedToken == null || !savedToken.toString().equals(token)) {
                return Result.error("请勿重复提交");
            }
        }
        
        // 4. 执行秒杀
        Long orderId = seckillService.seckill(userId, goodsId);
        
        if (orderId == -1L) {
            return Result.error("商品不存在或秒杀已结束");
        } else if (orderId == 0L) {
            return Result.error("排队中，请稍后重试");
        } else {
            return Result.success(orderId);
        }
    }

    @GetMapping("/result/{goodsId}")
    public Result<Long> result(@PathVariable Long goodsId, @RequestParam Long userId) {
        Long result = seckillService.getSeckillResult(userId, goodsId);
        
        if (result == -1L) {
            return Result.error("秒杀失败");
        } else if (result == 0L) {
            return Result.success(0L);
        } else {
            return Result.success(result);
        }
    }

    /**
     * 获取客户端IP地址
     */
    private String getClientIp(HttpServletRequest request) {
        String ip = request.getHeader("X-Forwarded-For");
        if (ip == null || ip.isEmpty() || "unknown".equalsIgnoreCase(ip)) {
            ip = request.getHeader("Proxy-Client-IP");
        }
        if (ip == null || ip.isEmpty() || "unknown".equalsIgnoreCase(ip)) {
            ip = request.getHeader("WL-Proxy-Client-IP");
        }
        if (ip == null || ip.isEmpty() || "unknown".equalsIgnoreCase(ip)) {
            ip = request.getHeader("X-Real-IP");
        }
        if (ip == null || ip.isEmpty() || "unknown".equalsIgnoreCase(ip)) {
            ip = request.getRemoteAddr();
        }
        // 多级代理时取第一个IP
        if (ip != null && ip.contains(",")) {
            ip = ip.split(",")[0].trim();
        }
        return ip;
    }
}
