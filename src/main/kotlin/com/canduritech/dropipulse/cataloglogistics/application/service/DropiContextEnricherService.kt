package com.canduritech.dropipulse.cataloglogistics.application.service

import com.canduritech.dropipulse.cataloglogistics.domain.port.DropiMcpGatewayPort
import org.springframework.stereotype.Service

@Service
class DropiContextEnricherService(
    private val mcpGateway: DropiMcpGatewayPort
) {
    fun discoverMcpCapabilities(oauthToken: String?): List<String> =
        mcpGateway.listTools(oauthToken)

    fun queryCatalogContext(oauthToken: String?, productQuery: String): String =
        mcpGateway.callTool(oauthToken, "search_products", mapOf("query" to productQuery))

    fun quoteLogisticsContext(oauthToken: String?, destinationCity: String, productQuery: String): String {
        val catalogTrace = mcpGateway.callTool(oauthToken, "search_products", mapOf("query" to productQuery))
        val shippingTrace = mcpGateway.callTool(
            oauthToken,
            "calculate_shipping",
            mapOf("destination_city" to destinationCity, "product" to productQuery)
        )
        return "$catalogTrace || $shippingTrace"
    }

    fun inspectOrderStatus(oauthToken: String?, orderId: String): String =
        mcpGateway.callTool(oauthToken, "get_order_status", mapOf("order_id" to orderId))
}