#!/bin/bash
# Script to configure Keycloak realm using the Admin CLI

echo "Waiting for Keycloak to be fully ready..."
sleep 10

echo "Creating logistics-realm..."
docker exec keycloak /opt/keycloak/bin/kcadm.sh config credentials \
  --server http://localhost:8080 \
  --realm master \
  --user admin \
  --password admin

docker exec keycloak /opt/keycloak/bin/kcadm.sh create realms \
  -s realm=logistics-realm \
  -s enabled=true

echo "Creating roles..."
docker exec keycloak /opt/keycloak/bin/kcadm.sh create roles \
  -r logistics-realm \
  -s name=ADMIN \
  -s description="Administrator role"

docker exec keycloak /opt/keycloak/bin/kcadm.sh create roles \
  -r logistics-realm \
  -s name=WAREHOUSE_MANAGER \
  -s description="Warehouse Manager role"

docker exec keycloak /opt/keycloak/bin/kcadm.sh create roles \
  -r logistics-realm \
  -s name=CLIENT \
  -s description="Client role"

echo "Creating groups..."
docker exec keycloak /opt/keycloak/bin/kcadm.sh create groups \
  -r logistics-realm \
  -s name=admins

docker exec keycloak /opt/keycloak/bin/kcadm.sh create groups \
  -r logistics-realm \
  -s name=warehouse-managers

docker exec keycloak /opt/keycloak/bin/kcadm.sh create groups \
  -r logistics-realm \
  -s name=clients

echo "Creating client: logistics-frontend..."
docker exec keycloak /opt/keycloak/bin/kcadm.sh create clients \
  -r logistics-realm \
  -s clientId=logistics-frontend \
  -s enabled=true \
  -s publicClient=true \
  -s 'redirectUris=["*"]' \
  -s 'webOrigins=["*"]' \
  -s standardFlowEnabled=true \
  -s directAccessGrantsEnabled=true

echo "Creating client: logistics-api..."
docker exec keycloak /opt/keycloak/bin/kcadm.sh create clients \
  -r logistics-realm \
  -s clientId=logistics-api \
  -s enabled=true \
  -s bearerOnly=true

echo "Keycloak realm configuration complete!"
echo "You can access the admin console at: http://localhost:8080/admin"
echo "Username: admin"
echo "Password: admin"
