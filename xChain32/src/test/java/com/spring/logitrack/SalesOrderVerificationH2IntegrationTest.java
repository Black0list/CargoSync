package com.spring.logitrack;

import com.spring.logitrack.dto.auth.JwtAuthResponse;
import com.spring.logitrack.dto.salesOrder.SalesOrderCreateDTO;
import com.spring.logitrack.dto.salesOrder.SalesOrderResponseWithWarningsDTO;
import com.spring.logitrack.dto.salesOrderLine.SalesOrderLineCreateDTO;
import com.spring.logitrack.dto.user.UserLoginDTO;
import com.spring.logitrack.entity.*;
import com.spring.logitrack.entity.enums.OrderStatus;
import com.spring.logitrack.entity.enums.Role;
import com.spring.logitrack.repository.*;
import com.spring.logitrack.service.SalesOrderService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.*;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test-h2")
public class SalesOrderVerificationH2IntegrationTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private SalesOrderRepository salesOrderRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private WarehouseRepository warehouseRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private InventoryRepository inventoryRepository;

    @Autowired
    private SalesOrderService salesOrderService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private String token;
    private User client;
    private Warehouse warehouse;
    private Product product;

    @BeforeEach
    void setUp() {
        salesOrderRepository.deleteAll();
        inventoryRepository.deleteAll();
        productRepository.deleteAll();
        warehouseRepository.deleteAll();
        userRepository.deleteAll();

        // 1. Create ADMIN user and login to get token
        User admin = User.builder()
                .email("admin@example.com")
                .name("Admin")
                .password(passwordEncoder.encode("password"))
                .role(Role.ADMIN)
                .active(true)
                .build();
        userRepository.save(admin);

        UserLoginDTO loginDto = new UserLoginDTO();
        loginDto.setEmail("admin@example.com");
        loginDto.setPassword("password");
        ResponseEntity<JwtAuthResponse> loginResponse = restTemplate.postForEntity(
                "/api/auth/login",
                loginDto,
                JwtAuthResponse.class
        );
        token = loginResponse.getBody().getAccessToken();

        // 2. Create Client, Warehouse, Product
        client = User.builder()
                .email("client@example.com")
                .name("Client")
                .password(passwordEncoder.encode("password"))
                .role(Role.CLIENT)
                .active(true)
                .build();
        userRepository.save(client);

        warehouse = Warehouse.builder()
                .name("Main Warehouse")
                .code("WH-H2-001")
                .location("Casablanca")
                .manager(admin)
                .active(true)
                .build();
        warehouseRepository.save(warehouse);

        product = Product.builder()
                .sku("PROD-H2-001")
                .name("Verification Product H2")
                .description("Verification Product Description")
                .unit("UNIT")
                .price(BigDecimal.valueOf(100))
                .active(true)
                .build();
        productRepository.save(product);

        // 3. Add Inventory
        Inventory inventory = Inventory.builder()
                .product(product)
                .warehouse(warehouse)
                .qtyOnHand(100)
                .qtyReserved(0)
                .build();
        inventoryRepository.save(inventory);
    }

    @Test
    void verifyCutOffAndTTLFlow() {
        // --- A. VERIFY CUT-OFF LOGIC ---
        SalesOrderCreateDTO createDTO = new SalesOrderCreateDTO();
        createDTO.setClientId(client.getId());
        createDTO.setWarehouseId(warehouse.getId());
        createDTO.setCountry("Morocco");
        createDTO.setCity("Casablanca");
        createDTO.setStreet("Test Street");
        createDTO.setZip("20000");

        SalesOrderLineCreateDTO lineDTO = new SalesOrderLineCreateDTO();
        lineDTO.setProductId(product.getId());
        lineDTO.setQtyOrdered(10);
        createDTO.setLines(List.of(lineDTO));

        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        HttpEntity<SalesOrderCreateDTO> entity = new HttpEntity<>(createDTO, headers);

        ResponseEntity<SalesOrderResponseWithWarningsDTO> createResponse = restTemplate.postForEntity(
                "/api/sales-orders",
                entity,
                SalesOrderResponseWithWarningsDTO.class
        );

        assertThat(createResponse.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        SalesOrderResponseWithWarningsDTO body = createResponse.getBody();
        
        // Since current time (22:35) is after 15:00, cut-off should be applied.
        assertThat(body.getOrder().getPlannedDate()).isNotNull();
        assertThat(body.getOrder().getPlanningNote()).contains("15:00 cut-off");

        Long orderId = body.getOrder().getId();

        // --- B. VERIFY RESERVATION AND TTL FLOW ---
        // 1. Reserve the order via PatchMapping
        ResponseEntity<SalesOrderResponseWithWarningsDTO> reserveResponse = restTemplate.exchange(
                "/api/sales-orders/" + orderId + "/status?status=RESERVED",
                HttpMethod.PATCH,
                new HttpEntity<>(headers),
                SalesOrderResponseWithWarningsDTO.class
        );

        assertThat(reserveResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(reserveResponse.getBody().getOrder().getStatus()).isEqualTo(OrderStatus.RESERVED);
        assertThat(reserveResponse.getBody().getOrder().getReservedAt()).isNotNull();

        // 2. Manually expire the reservation in the database
        SalesOrder order = salesOrderRepository.findById(orderId).get();
        order.setReservedAt(LocalDateTime.now().minusHours(25));
        salesOrderRepository.save(order);

        // 3. Trigger manual cleanup (simulating the scheduler)
        salesOrderService.releaseExpiredReservations();

        // 4. Verify order is back to CREATED and reservedAt is null
        SalesOrder updatedOrder = salesOrderRepository.findById(orderId).get();
        assertThat(updatedOrder.getStatus()).isEqualTo(OrderStatus.CREATED);
        assertThat(updatedOrder.getReservedAt()).isNull();

        // 5. Verify inventory is released
        Inventory inv = inventoryRepository.findTopByProduct_IdAndWarehouse_IdOrderByIdDesc(product.getId(), warehouse.getId()).get();
        assertThat(inv.getQtyReserved()).isEqualTo(0);
    }
}
