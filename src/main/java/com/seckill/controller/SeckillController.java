package com.seckill.controller;

import com.seckill.service.SeckillService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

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

    @GetMapping("/list")
    public Object list() {
        return seckillService.getSeckillGoodsList();
    }

    @GetMapping("/detail/{goodsId}")
    public Object detail(@PathVariable Long goodsId) {
        return seckillService.getGoodsDetail(goodsId);
    }

    @PostMapping("/{goodsId}")
    public Result<Long> seckill(@PathVariable Long goodsId, @RequestParam Long userId) {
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
}
