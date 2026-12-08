$baseUrl = "http://localhost:8080/api/v1"

Write-Host ""
Write-Host "============================================" -ForegroundColor Cyan
Write-Host "       AIRBNB API ENDPOINT TEST"
Write-Host "============================================" -ForegroundColor Cyan
Write-Host ""

$passed = 0
$failed = 0
$reachable = 0

# =========================================================
# TEST USER
# =========================================================

$testEmail = "testuser_$(Get-Date -Format 'yyyyMMddHHmmss')@example.com"
$testPassword = "Test@12345"
$testName = "API Test User"

$accessToken = $null
$refreshToken = $null

# =========================================================
# HELPER
# =========================================================

function Test-Endpoint {
    param(
        [string]$Name,
        [string]$Method,
        [string]$Uri,
        [string]$Body = $null,
        [hashtable]$Headers = @{},
        [int[]]$Expected = @(200,201,204)
    )

    $url = $baseUrl + $Uri

    try {
        $params = @{
            Uri = $url
            Method = $Method
            UseBasicParsing = $true
            TimeoutSec = 10
            ErrorAction = "Stop"
            Headers = $Headers
        }

        if ($Body) {
            $params.Body = $Body
            $params.ContentType = "application/json"
        }

        $response = Invoke-WebRequest @params
        $status = [int]$response.StatusCode

        if ($Expected -contains $status) {
            Write-Host "[PASS] $Method $Uri -> $status    $Name" -ForegroundColor Green
            $script:passed++
        }
        else {
            Write-Host "[CHECK] $Method $Uri -> $status    $Name" -ForegroundColor Yellow
            $script:reachable++
        }

        return $response
    }
    catch {
        $status = $null

        if ($_.Exception.Response) {
            try {
                $status = [int]$_.Exception.Response.StatusCode
            }
            catch {}
        }

        if ($status) {
            Write-Host "[REACHABLE] $Method $Uri -> $status    $Name" -ForegroundColor Yellow
            $script:reachable++
        }
        else {
            Write-Host "[FAIL] $Method $Uri -> CONNECTION ERROR    $Name" -ForegroundColor Red
            $script:failed++
        }

        return $null
    }
}

# =========================================================
# 1. SIGNUP
# =========================================================

Write-Host "----- AUTHENTICATION -----" -ForegroundColor Cyan

$signupBody = @{
    email = $testEmail
    password = $testPassword
    name = $testName
} | ConvertTo-Json -Compress

$signupResponse = Test-Endpoint `
    -Name "Auth Signup" `
    -Method "POST" `
    -Uri "/auth/signup" `
    -Body $signupBody `
    -Expected @(201)

# =========================================================
# 2. LOGIN
# =========================================================

$loginBody = @{
    email = $testEmail
    password = $testPassword
} | ConvertTo-Json -Compress

try {

    $loginResponse = Invoke-WebRequest `
        -Uri "$baseUrl/auth/login" `
        -Method POST `
        -ContentType "application/json" `
        -Body $loginBody `
        -UseBasicParsing `
        -SessionVariable session `
        -TimeoutSec 10 `
        -ErrorAction Stop

    $loginStatus = [int]$loginResponse.StatusCode

    if ($loginStatus -ge 200 -and $loginStatus -lt 300) {

        Write-Host "[PASS] POST /auth/login -> $loginStatus    Auth Login" -ForegroundColor Green
        $passed++

        $loginJson = $loginResponse.Content | ConvertFrom-Json

        $accessToken = $loginJson.data.accessToken

        # Get refresh token from cookie
        if ($session.Cookies.Count -gt 0) {
            foreach ($cookie in $session.Cookies) {
                if ($cookie.Name -eq "refreshToken") {
                    $refreshToken = $cookie.Value
                }
            }
        }

    }
    else {
        Write-Host "[CHECK] POST /auth/login -> $loginStatus    Auth Login" -ForegroundColor Yellow
        $reachable++
    }

}
catch {

    $status = $null

    if ($_.Exception.Response) {
        try {
            $status = [int]$_.Exception.Response.StatusCode
        }
        catch {}
    }

    Write-Host "[FAIL] POST /auth/login -> $status    Auth Login" -ForegroundColor Red
    $failed++
}

# =========================================================
# 3. REFRESH TOKEN
# =========================================================

if ($refreshToken) {

    try {

        $refreshResponse = Invoke-WebRequest `
            -Uri "$baseUrl/auth/refresh" `
            -Method POST `
            -WebSession $session `
            -UseBasicParsing `
            -TimeoutSec 10 `
            -ErrorAction Stop

        $status = [int]$refreshResponse.StatusCode

        if ($status -ge 200 -and $status -lt 300) {
            Write-Host "[PASS] POST /auth/refresh -> $status    Auth Refresh" -ForegroundColor Green
            $passed++

            $refreshJson = $refreshResponse.Content | ConvertFrom-Json

            if ($refreshJson.data.accessToken) {
                $accessToken = $refreshJson.data.accessToken
            }
        }
        else {
            Write-Host "[CHECK] POST /auth/refresh -> $status    Auth Refresh" -ForegroundColor Yellow
            $reachable++
        }

    }
    catch {

        $status = $null

        if ($_.Exception.Response) {
            try {
                $status = [int]$_.Exception.Response.StatusCode
            }
            catch {}
        }

        Write-Host "[FAIL] POST /auth/refresh -> $status    Auth Refresh" -ForegroundColor Red
        $failed++
    }

}
else {
    Write-Host "[FAIL] POST /auth/refresh -> NO COOKIE    Auth Refresh" -ForegroundColor Red
    $failed++
}

# =========================================================
# AUTH HEADER
# =========================================================

$authHeaders = @{}

if ($accessToken) {
    $authHeaders["Authorization"] = "Bearer $accessToken"
}

Write-Host ""
Write-Host "----- BROWSE -----" -ForegroundColor Cyan

# =========================================================
# 4. HOTEL SEARCH
# =========================================================

$searchBody = @{
    city = "Mumbai"
    startDate = "2026-09-01"
    endDate = "2026-09-05"
    roomsCount = 1
    page = 0
    size = 10
} | ConvertTo-Json -Compress

Test-Endpoint `
    -Name "Hotel Search" `
    -Method "POST" `
    -Uri "/hotels/search" `
    -Body $searchBody

# =========================================================
# 5. HOTEL INFO
# =========================================================

$infoBody = @{
    startDate = "2026-09-01"
    endDate = "2026-09-05"
    roomsCount = 1
} | ConvertTo-Json -Compress

Test-Endpoint `
    -Name "Hotel Info" `
    -Method "POST" `
    -Uri "/hotels/2/info" `
    -Body $infoBody

# =========================================================
# BOOKINGS
# =========================================================

Write-Host ""
Write-Host "----- BOOKINGS -----" -ForegroundColor Cyan

Test-Endpoint `
    -Name "Booking Init" `
    -Method "POST" `
    -Uri "/bookings/init" `
    -Body '{}' `
    -Headers $authHeaders

Test-Endpoint `
    -Name "Add Guests" `
    -Method "POST" `
    -Uri "/bookings/1/addGuests" `
    -Body '{}' `
    -Headers $authHeaders

Test-Endpoint `
    -Name "Booking Payment" `
    -Method "POST" `
    -Uri "/bookings/1/payments" `
    -Body '{}' `
    -Headers $authHeaders

Test-Endpoint `
    -Name "Cancel Booking" `
    -Method "POST" `
    -Uri "/bookings/1/cancel" `
    -Body '{}' `
    -Headers $authHeaders

Test-Endpoint `
    -Name "Booking Status" `
    -Method "GET" `
    -Uri "/bookings/1/status" `
    -Headers $authHeaders

# =========================================================
# USERS
# =========================================================

Write-Host ""
Write-Host "----- USERS -----" -ForegroundColor Cyan

Test-Endpoint `
    -Name "My Profile" `
    -Method "GET" `
    -Uri "/users/profile" `
    -Headers $authHeaders

Test-Endpoint `
    -Name "My Bookings" `
    -Method "GET" `
    -Uri "/users/myBookings" `
    -Headers $authHeaders

Test-Endpoint `
    -Name "My Guests" `
    -Method "GET" `
    -Uri "/users/guests" `
    -Headers $authHeaders

Test-Endpoint `
    -Name "Update Profile" `
    -Method "PATCH" `
    -Uri "/users/profile" `
    -Body '{}' `
    -Headers $authHeaders

Test-Endpoint `
    -Name "Add Guest" `
    -Method "POST" `
    -Uri "/users/guests" `
    -Body '{}' `
    -Headers $authHeaders

Test-Endpoint `
    -Name "Update Guest" `
    -Method "PUT" `
    -Uri "/users/guests/999999" `
    -Body '{}' `
    -Headers $authHeaders

Test-Endpoint `
    -Name "Delete Guest" `
    -Method "DELETE" `
    -Uri "/users/guests/999999" `
    -Headers $authHeaders

# =========================================================
# ADMIN
# =========================================================

Write-Host ""
Write-Host "----- ADMIN -----" -ForegroundColor Cyan
Write-Host "Expected: 403 because test user has GUEST role." -ForegroundColor DarkYellow

Test-Endpoint `
    -Name "Create Hotel" `
    -Method "POST" `
    -Uri "/admin/hotels" `
    -Body '{}' `
    -Headers $authHeaders `
    -Expected @(403)

Test-Endpoint `
    -Name "Get Hotel" `
    -Method "GET" `
    -Uri "/admin/hotels/2" `
    -Headers $authHeaders `
    -Expected @(403)

Test-Endpoint `
    -Name "Get All Hotels" `
    -Method "GET" `
    -Uri "/admin/hotels" `
    -Headers $authHeaders `
    -Expected @(403)

Test-Endpoint `
    -Name "Activate Hotel" `
    -Method "PATCH" `
    -Uri "/admin/hotels/2/activate" `
    -Headers $authHeaders `
    -Expected @(403)

# =========================================================
# WEBHOOK
# =========================================================

Write-Host ""
Write-Host "----- WEBHOOK -----" -ForegroundColor Cyan

Test-Endpoint `
    -Name "Payment Webhook" `
    -Method "POST" `
    -Uri "/webhook/payment" `
    -Body '{}' `
    -Expected @(200,400)

# =========================================================
# SUMMARY
# =========================================================

Write-Host ""
Write-Host "============================================" -ForegroundColor Cyan
Write-Host "             TEST SUMMARY" -ForegroundColor Cyan
Write-Host "============================================" -ForegroundColor Cyan
Write-Host "TOTAL TESTS : $($passed + $reachable + $failed)"
Write-Host "PASSED      : $passed" -ForegroundColor Green
Write-Host "REACHABLE   : $reachable" -ForegroundColor Yellow
Write-Host "FAILED      : $failed" -ForegroundColor Red
Write-Host "============================================" -ForegroundColor Cyan