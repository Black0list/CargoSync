$ErrorActionPreference = "Stop"
try {
    $body = @{
        grant_type = "password"
        client_id = "logistics-frontend"
        username = "blacklist"
        password = "123123"
    }
    $response = Invoke-RestMethod -Method Post -Uri "http://localhost:8080/realms/logistics-realm/protocol/openid-connect/token" -Body $body
    $token = $response.access_token

    Write-Host "Token obtained."
    $apiResponse = Invoke-RestMethod -Method Get -Uri "http://localhost:9092/api/users" -Headers @{ Authorization = "Bearer $token" }
    Write-Host "API Success! Data:"
    $apiResponse | ConvertTo-Json -Depth 1
} catch {
    Write-Host "API Error: $($_.Exception.Message)"
    if ($_.Exception.Response) {
         $reader = New-Object System.IO.StreamReader $_.Exception.Response.GetResponseStream()
         $reader.ReadToEnd()
    }
}
