package com.spring.logitrack.repository;

import com.spring.logitrack.entity.SalesOrder;
import com.spring.logitrack.entity.enums.OrderStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

public interface SalesOrderRepository extends JpaRepository<SalesOrder, Long> {
    List<SalesOrder> findByStatusInAndReservedAtBefore(Collection<OrderStatus> statuses, LocalDateTime dateTime);
}
