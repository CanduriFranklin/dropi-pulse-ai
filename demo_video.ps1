chcp 65001 | Out-Null
[System.Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$OutputEncoding = [System.Text.Encoding]::UTF8

function Write-FastStream {
    param(
        [string]$Text,
        [int]$DelayMs = 8,
        [ConsoleColor]$Color = [ConsoleColor]::White
    )
    $prevColor = [Console]::ForegroundColor
    [Console]::ForegroundColor = $Color
    $words = $Text -split '(\s+)'
    foreach ($w in $words) {
        [Console]::Write($w)
        if ($w.Trim().Length -gt 0) { Start-Sleep -Milliseconds $DelayMs }
    }
    [Console]::WriteLine()
    [Console]::ForegroundColor = $prevColor
}

$pass = $env:DEMO_SPRING_PASS
if ([string]::IsNullOrWhiteSpace($pass)) {
    Write-Host "Define `$env:DEMO_SPRING_PASS antes de grabar." -ForegroundColor Red
    exit 1
}

$b64 = [System.Convert]::ToBase64String([System.Text.Encoding]::ASCII.GetBytes("user:$pass"))
$headers = @{ Authorization = "Basic $b64"; "Content-Type" = "application/json; charset=utf-8" }

Write-Host "`n[1/4] MCP Dropi (Solo Lectura)" -ForegroundColor Cyan
$mcp = Invoke-RestMethod -Method Get -Uri "http://localhost:8085/api/v1/hackathon/mcp-tools" -Headers $headers
Write-FastStream -Text "Servidor: $($mcp.mcpServer) | Herramientas activas: $($mcp.tools.Count) (consulta de ordenes, catalogo, transportadoras y cotizacion de envios)" -DelayMs 5 -Color Gray

Write-Host "`n[2/4] Agente 1: Auditoria COD Asincrona (Kafka + Virtual Threads)" -ForegroundColor Cyan
$kafka = Invoke-RestMethod -Method Post -Uri "http://localhost:8085/api/v1/hackathon/kafka-audit-demo" -Headers $headers
Write-FastStream -Text "Topico: $($kafka.topic) | Ordenes auditadas en paralelo: $($kafka.publishedEvents.orderId -join ', ')" -DelayMs 5 -Color Gray
Start-Sleep -Seconds 2

Write-Host "`n[3/4] Agente 2: Enriquecimiento en Vivo con IBM watsonx (Granite)" -ForegroundColor Cyan
$enriched = Invoke-RestMethod -Method Post -Uri "http://localhost:8085/api/v1/hackathon/enrich-recent?limit=3" -Headers $headers
foreach ($item in $enriched) {
    $color = if ($item.enrichedSummary -match "HOLD_OR_PAUSE") { [ConsoleColor]::Red } elseif ($item.enrichedSummary -match "VERIFY_WHATSAPP") { [ConsoleColor]::Yellow } else { [ConsoleColor]::Green }
    Write-FastStream -Text " -> $($item.orderId) [$($item.campaignId)] | Confianza: $($item.confidenceScore)" -DelayMs 4 -Color White
    Write-FastStream -Text "    $($item.enrichedSummary)" -DelayMs 8 -Color $color
}

Write-Host "`n[4/4] Agente 3: Asesor Estrategico COD (PostgreSQL 18)" -ForegroundColor Cyan
$q = @{ question = "Que campana debo pausar primero y cual confirmar por WhatsApp hoy?"; limit = 30 } | ConvertTo-Json
$advisor = Invoke-RestMethod -Method Post -Uri "http://localhost:8085/api/v1/hackathon/chat-advisor" -Headers $headers -Body $q
Write-FastStream -Text "Veredictos analizados: $($advisor.verdictsAnalyzed) | Confianza: $($advisor.confidenceScore)" -DelayMs 5 -Color Gray
Write-FastStream -Text "Dictamen IA: $($advisor.answer)" -DelayMs 8 -Color Cyan