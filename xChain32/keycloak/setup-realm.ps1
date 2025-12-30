# PowerShell script to configure Keycloak realm using the Admin CLI

Write-Host "Configuring Keycloak Admin CLI..."
docker exec keycloak /opt/keycloak/bin/kcadm.sh config credentials `
  --server http://localhost:8080 `
  --realm master `
  --user admin `
  --password admin

Write-Host "Creating logistics-realm..."
docker exec keycloak /opt/keycloak/bin/kcadm.sh create realms `
  -s realm=logistics-realm `
  -s enabled=true

Write-Host "Creating roles..."
docker exec keycloak /opt/keycloak/bin/kcadm.sh create roles `
  -r logistics-realm `
  -s name=ADMIN `
  -s 'description=Administrator role'

docker exec keycloak /opt/keycloak/bin/kcadm.sh create roles `
  -r logistics-realm `
  -s name=WAREHOUSE_MANAGER `
  -s 'description=Warehouse Manager role'

docker exec keycloak /opt/keycloak/bin/kcadm.sh create roles `
  -r logistics-realm `
  -s name=CLIENT `
  -s 'description=Client role'

Write-Host "Creating client: logistics-frontend..."
docker exec keycloak /opt/keycloak/bin/kcadm.sh create clients `
  -r logistics-realm `
  -s clientId=logistics-frontend `
  -s enabled=true `
  -s publicClient=true `
  -s 'redirectUris=["http://localhost:3000/*","http://localhost:9090/*"]' `
  -s 'webOrigins=["*"]' `
  -s standardFlowEnabled=true `
  -s directAccessGrantsEnabled=true

Write-Host "Creating client: logistics-api..."
docker exec keycloak /opt/keycloak/bin/kcadm.sh create clients `
  -r logistics-realm `
  -s clientId=logistics-api `
  -s enabled=true `
  -s bearerOnly=true

Write-Host "Keycloak realm configuration complete!"
Write-Host "You can access the admin console at: http://localhost:8080/admin"
Write-Host "Username: admin"
Write-Host "Password: admin"
