package com.canduritech.dropipulse.cataloglogistics.domain.model

import com.canduritech.dropipulse.shared.domain.CityName
import com.canduritech.dropipulse.shared.domain.Money

data class ProductSnapshot(
    val productId: String,
    val title: String,
    val supplierCost: Money,
    val available: Boolean
)

data class CarrierQuote(
    val carrierName: String,
    val destinationCity: CityName,
    val shippingCost: Money,
    val estimatedDays: Int
)
