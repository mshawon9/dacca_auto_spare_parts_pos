package com.daccaauto.pos.repository;

import com.daccaauto.pos.entity.CustomerEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CustomerRepository extends JpaRepository<CustomerEntity, Long> {
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select c from CustomerEntity c where c.id = :id")
    java.util.Optional<CustomerEntity> findForUpdate(@org.springframework.data.repository.query.Param("id") Long id);

    boolean existsByNameIgnoreCase(String name);

    boolean existsByNameIgnoreCaseAndIdNot(String name, Long id);

    Page<CustomerEntity> findAllByOrderByNameAsc(Pageable pageable);
}
