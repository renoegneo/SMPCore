package com.maxut.smpcore.buyer;

import java.math.BigDecimal;

public record Offer(String material, int amount, BigDecimal price, Integer limit) {
}
