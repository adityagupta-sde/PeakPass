param(
    [string]$BaseUrl = "http://localhost:8080",
    [int]$TicketQuantity = 25,
    [int]$TotalRequests = 100,
    [string]$AdminEmail = "admin@peakpass.local",
    [string]$AdminPassword = $env:PEAKPASS_SEED_ADMIN_PASSWORD,
    [string]$AdminKey = $env:PEAKPASS_ADMIN_API_KEY
)

$ErrorActionPreference = "Stop"

$token = ""
if ($AdminPassword) {
    $loginRes = Invoke-RestMethod -Method Post -Uri "$BaseUrl/api/auth/login" -ContentType "application/json" -Body (@{
        email = $AdminEmail
        password = $AdminPassword
    } | ConvertTo-Json)
    $token = $loginRes.token
}

$authHeaders = @{ "Content-Type" = "application/json" }
if ($token) { $authHeaders["Authorization"] = "Bearer $token" }
if ($AdminKey) { $authHeaders["X-Admin-Key"] = $AdminKey }

$ts = [DateTimeOffset]::UtcNow.ToUnixTimeMilliseconds()
$ev = Invoke-RestMethod -Method Post -Uri "$BaseUrl/api/events" -Headers $authHeaders -Body (@{
    name = "Benchmark-V3-$ts"
    description = "Controlled concurrency benchmark"
    venue = "Bench Arena"
    eventDate = "2028-01-15T19:00:00"
} | ConvertTo-Json)

$tt = Invoke-RestMethod -Method Post -Uri "$BaseUrl/api/ticket-types" -Headers $authHeaders -Body (@{
    name = "BENCH-V3-$ts"
    description = "Benchmark tier"
} | ConvertTo-Json)

Invoke-RestMethod -Method Post -Uri "$BaseUrl/api/inventories" -Headers $authHeaders -Body (@{
    eventId = $ev.id
    ticketTypeId = $tt.id
    price = 499.00
    quantity = $TicketQuantity
} | ConvertTo-Json) | Out-Null

Invoke-RestMethod -Method Post -Uri "$BaseUrl/api/bookings/v3/inventory/initialize" -Headers $authHeaders -Body (@{
    eventId = $ev.id
    ticketTypeId = $tt.id
    forceReconcile = $true
} | ConvertTo-Json) | Out-Null

$jobs = @()
$sw = [System.Diagnostics.Stopwatch]::StartNew()
1..$TotalRequests | ForEach-Object {
    $jobs += Start-Job -ScriptBlock {
        param($url, $eid, $tid, $jwt)
        $hdr = @{ "Content-Type" = "application/json" }
        if ($jwt) { $hdr["Authorization"] = "Bearer $jwt" }
        $t0 = [System.Diagnostics.Stopwatch]::StartNew()
        try {
            $r = Invoke-WebRequest -Method Post -Uri $url -Headers $hdr -Body "{`"userId`":1,`"eventId`":$eid,`"ticketTypeId`":$tid,`"quantity`":1}" -UseBasicParsing
            $t0.Stop()
            [PSCustomObject]@{ Status = [int]$r.StatusCode; Ms = $t0.Elapsed.TotalMilliseconds }
        } catch {
            $t0.Stop()
            [PSCustomObject]@{ Status = [int]$_.Exception.Response.StatusCode; Ms = $t0.Elapsed.TotalMilliseconds }
        }
    } -ArgumentList "$BaseUrl/api/bookings/v3/reserve", $ev.id, $tt.id, $token
}

Wait-Job $jobs | Out-Null
$sw.Stop()
$raw = Receive-Job $jobs
Remove-Job $jobs

$ok = ($raw | Where-Object { $_.Status -eq 201 }).Count
$fail = $TotalRequests - $ok
$sorted = ($raw | Select-Object -ExpandProperty Ms | Sort-Object)
$avg = [Math]::Round((($sorted | Measure-Object -Average).Average), 2)
$p95 = [Math]::Round($sorted[[Math]::Min($sorted.Count - 1, [int][Math]::Ceiling(0.95 * $sorted.Count) - 1)], 2)
$p99 = [Math]::Round($sorted[[Math]::Min($sorted.Count - 1, [int][Math]::Ceiling(0.99 * $sorted.Count) - 1)], 2)
$rps = [Math]::Round($TotalRequests / [Math]::Max($sw.Elapsed.TotalSeconds, 0.001), 2)
$oversold = [Math]::Max(0, $ok - $TicketQuantity)

[PSCustomObject]@{
    Strategy = "v3/reserve"
    Inventory = $TicketQuantity
    TotalReq = $TotalRequests
    Success = $ok
    Failed = $fail
    Oversold = $oversold
    RPS = $rps
    AvgMs = $avg
    P95Ms = $p95
    P99Ms = $p99
    ErrorPct = [Math]::Round(($fail * 100.0) / $TotalRequests, 2)
} | Format-Table -AutoSize
