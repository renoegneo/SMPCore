package com.maxut.smpcore.buyer;

import java.util.List;

public record BuyerProfile(String id, String title, List<Offer> offers) {
    public BuyerProfile {
        offers = List.copyOf(offers);
    }
}
