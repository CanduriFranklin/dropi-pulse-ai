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
        mcpGateway.callTool(
            oauthToken,
            "list_products",
            mapOf("search" to productQuery, "page_size" to 5)
        )

    fun quoteLogisticsContext(oauthToken: String?, destinationCity: String, productQuery: String): String {
        val catalogTrace = mcpGateway.callTool(
            oauthToken,
            "list_products",
            mapOf("search" to productQuery, "page_size" to 5)
        )
        val cityTrace = mcpGateway.callTool(
            oauthToken,
            "search_cities",
            mapOf("name" to destinationCity)
        )

        val productId = extractFirstIntField(catalogTrace, "id")
        val cityId = extractFirstIntField(cityTrace, "id")
        val shippingTrace = if (productId != null && cityId != null) {
            val zipCode = extractFirstStringField(cityTrace, "zip_code")
            val daneCode = extractFirstStringField(cityTrace, "cod_dane")
            val cityObj = buildMap<String, Any?> {
                put("id", cityId)
                put("zip_code", zipCode)
                if (!daneCode.isNullOrBlank()) {
                    put("dane_code", daneCode)
                }
            }
            mcpGateway.callTool(
                oauthToken,
                "quote_shipping",
                mapOf(
                    "cash_on_delivery" to true,
                    "destination_city" to cityObj,
                    "products" to listOf(
                        mapOf(
                            "id" to productId,
                            "type" to "SIMPLE",
                            "quantity" to 1,
                            "price" to 25.0
                        )
                    )
                )
            )
        } else {
            cityTrace
        }

        return "$catalogTrace || $shippingTrace"
    }

    fun inspectOrderStatus(oauthToken: String?, orderId: String): String =
        mcpGateway.callTool(oauthToken, "get_order", mapOf("id" to orderId))

    private fun extractFirstIntField(raw: String, fieldName: String): Int? =
        Regex(""""$fieldName"\s*:\s*(\d+)""").find(raw)?.groupValues?.getOrNull(1)?.toIntOrNull()

    private fun extractFirstStringField(raw: String, fieldName: String): String? =
        Regex(""""$fieldName"\s*:\s*"([^"]*)"""").find(raw)?.groupValues?.getOrNull(1)
}
