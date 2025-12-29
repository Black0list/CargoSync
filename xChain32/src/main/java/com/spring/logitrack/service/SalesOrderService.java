package com.spring.logitrack.service;

import com.spring.logitrack.util.DateUtils;

import com.spring.logitrack.dto.order.OrderCreateDTO;
import com.spring.logitrack.dto.inventoryMovement.InventoryMovementCreateDTO;
import com.spring.logitrack.dto.salesOrder.SalesOrderCreateDTO;
import com.spring.logitrack.dto.salesOrder.SalesOrderResponseDTO;
import com.spring.logitrack.dto.salesOrder.SalesOrderResponseWithWarningsDTO;
import com.spring.logitrack.dto.salesOrderLine.SalesOrderLineCreateDTO;
import com.spring.logitrack.entity.*;
import com.spring.logitrack.entity.enums.BackorderStatus;
import com.spring.logitrack.entity.enums.MovementType;
import com.spring.logitrack.entity.enums.OrderStatus;
import com.spring.logitrack.mapper.SalesOrderMapper;
import com.spring.logitrack.repository.*;
import jakarta.persistence.EntityNotFoundException;
import java.time.LocalTime;
import java.time.LocalDateTime;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Service
public class SalesOrderService {

    private final SalesOrderRepository orderRepo;
    private final UserRepository userRepo;
    private final WarehouseRepository warehouseRepo;
    private final ProductRepository productRepo;
    private final SalesOrderMapper mapper;
    private final InventoryRepository inventoryRepository;
    private final InventoryService inventoryService;
    private final InventoryMovementService inventoryMovementService;
    private final BackorderService backorderService;
    private final SalesOrderRepository salesOrderRepo;
    private final InventoryRepository inventoryRepo;
    private final BackorderRepository backorderRepository;

    @Autowired
    public SalesOrderService(SalesOrderRepository orderRepo, UserRepository userRepo,
                             WarehouseRepository warehouseRepo, ProductRepository productRepo,
                             SalesOrderMapper mapper, InventoryRepository inventoryRepository, InventoryService inventoryService , InventoryMovementService inventoryMovementService, BackorderService backorderService, InventoryRepository inventoryRepo, SalesOrderRepository salesOrderRepo, BackorderRepository backorderRepository) {
        this.orderRepo = orderRepo;
        this.userRepo = userRepo;
        this.warehouseRepo = warehouseRepo;
        this.productRepo = productRepo;
        this.mapper = mapper;
        this.inventoryRepository = inventoryRepository;
        this.inventoryService = inventoryService;
        this.inventoryMovementService = inventoryMovementService;
        this.backorderService = backorderService;
        this.salesOrderRepo = salesOrderRepo;
        this.inventoryRepo = inventoryRepo;
        this.backorderRepository = backorderRepository;
    }

    public List<SalesOrderResponseDTO> list() {
        return orderRepo.findAll().stream()
                .map(mapper::toResponse)
                .toList();
    }

    public SalesOrderResponseDTO get(Long id) {
        SalesOrder order = orderRepo.findById(id)
                .orElseThrow(() -> new RuntimeException("Sales order not found"));
        return mapper.toResponse(order);
    }

    public SalesOrderResponseWithWarningsDTO create(SalesOrderCreateDTO dto) {
        User client = userRepo.findById(dto.getClientId())
                .orElseThrow(() -> new RuntimeException("Client not found"));
        Warehouse warehouse = warehouseRepo.findById(dto.getWarehouseId())
                .orElseThrow(() -> new RuntimeException("Warehouse not found"));

        SalesOrder order = SalesOrder.builder()
                .client(client)
                .warehouse(warehouse)
                .country(dto.getCountry())
                .city(dto.getCity())
                .street(dto.getStreet())
                .zip(dto.getZip())
                .status(OrderStatus.CREATED)
                .build();

        // Cut-off Logic
        if (LocalTime.now().isAfter(LocalTime.of(15, 0))) {
            LocalDateTime nextBusinessDay = DateUtils.getNextBusinessDay(order.getCreatedAt());
            order.setPlannedDate(nextBusinessDay);
            order.setPlanningNote("Planned for next business day due to 15:00 cut-off");
        }

        List<String> warnings = new ArrayList<>();

        for (SalesOrderLineCreateDTO lineDTO : dto.getLines()) {
            Product product = productRepo.findById(lineDTO.getProductId())
                    .orElseThrow(() -> new RuntimeException("Product not found"));

            if (!product.isActive()) {
                warnings.add("Product '" + product.getName() + "' is inactive and was skipped.");
                continue;
            }

            SalesOrderLine line = new SalesOrderLine();
            line.setSalesOrder(order);
            line.setProduct(product);
            line.setPrice(product.getPrice());
            line.setQtyOrdered(lineDTO.getQtyOrdered());
            line.setQtyReserved(0);
            order.getLines().add(line);
        }

        try {
            SalesOrder saved = orderRepo.save(order);
            SalesOrderResponseDTO response = mapper.toResponse(saved);
            return mapper.toResponse(response, warnings);
        } catch (Exception e) {
            throw new DataIntegrityViolationException("Error while saving order: " + e.getMessage());
        }
    }

    public SalesOrderResponseWithWarningsDTO reserve(Long orderId) {
        SalesOrder order = orderRepo.findById(orderId)
                .orElseThrow(() -> new EntityNotFoundException("Sales order not found"));

        if(order.getStatus().equals(OrderStatus.RESERVED)){
            throw new RuntimeException("This Order already reserved");
        }

        List<String> warnings = new ArrayList<>();
        Warehouse warehouse = order.getWarehouse();

        for (SalesOrderLine line : order.getLines()) {
            Product product = line.getProduct();

            if (!product.isActive()) {
                warnings.add("Product '" + product.getName() + "' is inactive and was skipped during reservation.");
                continue;
            }

            Optional<Inventory> optInv = inventoryRepository
                    .findTopByProduct_IdAndWarehouse_IdOrderByIdDesc(product.getId(), warehouse.getId());

            if (optInv.isEmpty()) {
                warnings.add("Inventory not found for SKU '" + product.getSku() + "'.");
                continue;
            }

            Inventory inventory = optInv.get();
            int available = inventory.getQtyOnHand() - inventory.getQtyReserved();

            if (line.getQtyOrdered() > available) {
                int qtyNeeded = line.getQtyOrdered() - available;
                System.out.println("Qyy : "+qtyNeeded);

                Optional<Inventory> optHelper = inventoryService
                        .getHelperInventory(product.getId(), qtyNeeded, warehouse.getId());

                if (optHelper.isPresent()) {
                    Inventory helper = optHelper.get();
                    MakeExchangeBetweenWareHouses(helper, inventory, qtyNeeded);
                    inventory.setQtyOnHand(inventory.getQtyOnHand() + qtyNeeded);
                    inventory.setQtyReserved(inventory.getQtyReserved() + line.getQtyOrdered());
                    line.setQtyReserved(line.getQtyOrdered());
                    order.setStatus(OrderStatus.RESERVED);
                } else {
                    // Create backorder
                    OrderCreateDTO backorder = new OrderCreateDTO();
                    backorder.setSalesOrderId(order.getId());
                    backorder.setType("BACKORDER");
                    backorder.setProductId(product.getId());
                    backorder.setQty(qtyNeeded);
                    backorder.setExtraQty(0);
                    backorder.setStatus(BackorderStatus.PENDING);
                    backorderService.create(backorder);

                    inventory.setQtyReserved(inventory.getQtyReserved() + available);
                    line.setQtyReserved(available);
                    order.setStatus(OrderStatus.BACKORDER);

                    warnings.add("Backorder created for SKU '" + product.getSku()
                            + "' due to insufficient stock (" + qtyNeeded + " units).");
                }

            } else {
                // enough stock
                inventory.setQtyReserved(inventory.getQtyReserved() + line.getQtyOrdered());
                line.setQtyReserved(line.getQtyOrdered());
                order.setStatus(OrderStatus.RESERVED);
            }

            inventoryRepository.save(inventory);
        }

        order.setReservedAt(LocalDateTime.now());
        SalesOrder saved = orderRepo.save(order);
        return mapper.toResponse(mapper.toResponse(saved), warnings);
    }

    @Transactional
    protected void MakeExchangeBetweenWareHouses(Inventory inventoryHelper, Inventory inventory, int qty) {
        inventoryHelper.setQtyOnHand(inventoryHelper.getQtyOnHand() - qty);

        InventoryMovementCreateDTO outDTO = new InventoryMovementCreateDTO();
        outDTO.setInventoryId(inventoryHelper.getId());
        outDTO.setType(MovementType.OUTBOUND);
        outDTO.setQty(qty);

        InventoryMovementCreateDTO inDTO = new InventoryMovementCreateDTO();
        inDTO.setInventoryId(inventory.getId());
        inDTO.setType(MovementType.INBOUND);
        inDTO.setQty(qty);

        inventoryRepository.save(inventoryHelper);
        inventoryRepository.save(inventory);
        inventoryMovementService.create(outDTO);
        inventoryMovementService.create(inDTO);
    }

    public SalesOrderResponseDTO update(Long id, SalesOrderCreateDTO dto) {
        SalesOrder existing = orderRepo.findById(id)
                .orElseThrow(() -> new RuntimeException("Sales order not found"));

        if((existing.getStatus().equals(OrderStatus.SHIPPED) || existing.getStatus().equals(OrderStatus.DELIVERED)) && dto.getStatus().equals(OrderStatus.CANCELLED)){
            throw new RuntimeException("You cant Cant cancel the order its "+existing.getStatus().toString().toLowerCase());
        }

        mapper.patch(existing, dto);
        return mapper.toResponse(orderRepo.save(existing));
    }

    public void delete(Long id, boolean hard) {
        SalesOrder order = orderRepo.findById(id)
                .orElseThrow(() -> new RuntimeException("Sales order not found"));
        orderRepo.delete(order);
    }

    public SalesOrderResponseWithWarningsDTO updateStatus(Long id, String status) {
        SalesOrder order = orderRepo.findById(id)
                .orElseThrow(() -> new RuntimeException("Sales order not found"));

        if(status.equals(OrderStatus.CANCELLED.name()) && (order.getStatus().equals(OrderStatus.SHIPPED) || order.getStatus().equals(OrderStatus.DELIVERED))){
            throw new RuntimeException("Cant change status while sales order in : "+order.getStatus().name().toUpperCase());
        }

        if(status.equals(OrderStatus.CANCELLED.name()) && order.getStatus().equals(OrderStatus.RESERVED)){
            return cancelWhileReserve(order);
        }

        if(status.equals(OrderStatus.RESERVED.name())){
            return reserve(order.getId());
        } else if(status.equals(OrderStatus.SHIPPED.name())){
            return shipping(order);
        }

        return mapper.toResponse(mapper.toResponse(orderRepo.save(order)), new ArrayList<>());
    }

    private SalesOrderResponseWithWarningsDTO shipping(SalesOrder order) {
        List<String> warnings = new ArrayList<>();

        for (SalesOrderLine line : order.getLines()) {

            if(line.getQtyOrdered() != line.getQtyReserved()){
                warnings.add("Cant Ship the product cuz still not fulfilled : "+line.getProduct().getName());
                break;
            }

            Product product = line.getProduct();

            Inventory inventory = inventoryRepo.findTopByProduct_IdAndWarehouse_IdOrderByIdDesc(product.getId(), order.getWarehouse().getId())
                    .orElseThrow(() -> new EntityNotFoundException(
                            "No inventory found for product ID: " + product.getId()));

            if (line.getQtyReserved() > 0) {

                int newReserved = inventory.getQtyReserved() - line.getQtyReserved();
                int newQtyOnHand = inventory.getQtyOnHand() - line.getQtyReserved();
                inventory.setQtyReserved(newReserved);
                inventory.setQtyOnHand(newQtyOnHand);

            }

            inventoryRepo.save(inventory);
        }

        if(warnings.isEmpty()) order.setStatus(OrderStatus.SHIPPED);
        salesOrderRepo.saveAndFlush(order);


        SalesOrderResponseDTO salesOrderResponseDTO = mapper.toResponse(order);

        SalesOrderResponseWithWarningsDTO response = mapper.toResponse(salesOrderResponseDTO, warnings);
        response.setWarnings(warnings);

        return response;
    }

    protected SalesOrderResponseWithWarningsDTO cancelWhileReserve(SalesOrder order) {

        List<String> warnings = new ArrayList<>();

        for (SalesOrderLine line : order.getLines()) {
            Product product = line.getProduct();

            Inventory inventory = inventoryRepo.findTopByProduct_IdAndWarehouse_IdOrderByIdDesc(product.getId(), order.getWarehouse().getId())
                    .orElseThrow(() -> new EntityNotFoundException(
                            "No inventory found for product ID: " + product.getId()));

            int reservedBefore = line.getQtyReserved();

            if (line.getQtyReserved() > 0) {

                int newReserved = inventory.getQtyReserved() - line.getQtyReserved();
                inventory.setQtyReserved(newReserved);

                line.setQtyReserved(0);

                warnings.add(String.format(
                        "Reservation of %d units for product '%s' (SKU: %s) has been cancelled.",
                        reservedBefore,
                        product.getName(),
                        product.getSku()
                ));
            }
            inventoryRepo.save(inventory);
        }

        order.setStatus(OrderStatus.CANCELLED);
        salesOrderRepo.saveAndFlush(order);


        SalesOrderResponseDTO salesOrderResponseDTO = mapper.toResponse(order);

        SalesOrderResponseWithWarningsDTO response = mapper.toResponse(salesOrderResponseDTO, warnings);
        response.setWarnings(warnings);

        return response;
    }

    @Transactional
    public void releaseExpiredReservations() {
        LocalDateTime expirationThreshold = LocalDateTime.now().minusHours(24);
        List<SalesOrder> expiredOrders = orderRepo.findByStatusInAndReservedAtBefore(
                List.of(OrderStatus.RESERVED, OrderStatus.BACKORDER),
                expirationThreshold
        );

        for (SalesOrder order : expiredOrders) {
            cancelWhileReserve(order);
            
            // If it was a backorder, delete the backorder entries
            List<Backorder> backorders = backorderRepository.findBySalesOrder_Id(order.getId());
            if (!backorders.isEmpty()) {
                backorderRepository.deleteAll(backorders);
            }

            order.setStatus(OrderStatus.CREATED);
            order.setReservedAt(null);
            orderRepo.save(order);
        }
    }

}
