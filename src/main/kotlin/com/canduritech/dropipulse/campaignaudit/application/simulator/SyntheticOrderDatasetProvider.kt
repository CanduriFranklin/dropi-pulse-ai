package com.canduritech.dropipulse.campaignaudit.application.simulator

import com.canduritech.dropipulse.campaignaudit.domain.model.CampaignOrderAggregate
import com.canduritech.dropipulse.shared.domain.CampaignId
import com.canduritech.dropipulse.shared.domain.CityName
import com.canduritech.dropipulse.shared.domain.Money
import com.canduritech.dropipulse.shared.domain.OrderId
import org.springframework.stereotype.Component

@Component
class SyntheticOrderDatasetProvider {

    fun defaultBatch(): List<CampaignOrderAggregate> = listOf(
        CampaignOrderAggregate(
            orderId = OrderId("ORD-COD-101"),
            campaignId = CampaignId("Meta-Ads-Hogar-Scale"),
            productQuery = "Masajeador Cervical",
            destinationCity = CityName("Caracas"),
            salePrice = Money.of(29.00),
            supplierCost = Money.of(9.50),
            shippingCost = Money.of(4.80),
            adSpend = Money.of(4.20),
            buyerDeliveryRate = 0.91,
            synthetic = true
        ),
        CampaignOrderAggregate(
            orderId = OrderId("ORD-COD-102"),
            campaignId = CampaignId("TikTok-Ads-Skincare-Test"),
            productQuery = "Serum Facial",
            destinationCity = CityName("Maracaibo"),
            salePrice = Money.of(21.00),
            supplierCost = Money.of(9.50),
            shippingCost = Money.of(4.80),
            adSpend = Money.of(6.50),
            buyerDeliveryRate = 0.42,
            synthetic = true
        ),
        CampaignOrderAggregate(
            orderId = OrderId("ORD-COD-103"),
            campaignId = CampaignId("Meta-Ads-Audio-Pro"),
            productQuery = "Audifonos ANC",
            destinationCity = CityName("Valencia"),
            salePrice = Money.of(26.50),
            supplierCost = Money.of(9.50),
            shippingCost = Money.of(4.80),
            adSpend = Money.of(5.00),
            buyerDeliveryRate = 0.73,
            synthetic = true
        )
    )
}
