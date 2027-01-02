package com.daccaauto.pos.service;

import com.daccaauto.pos.dto.sale.SaleEditRequest;
import com.daccaauto.pos.entity.*;
import com.daccaauto.pos.repository.*;
import jakarta.persistence.Entity;
import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.core.type.classreading.CachingMetadataReaderFactory;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class SaleEditPersistenceTest {
    @Test void addingProductsToAnOldCreditInvoicePersistsLinesPricesStockAndRevision() throws Exception {
        var registry = new StandardServiceRegistryBuilder()
            .applySetting("hibernate.connection.driver_class", "org.h2.Driver")
            .applySetting("hibernate.connection.url", "jdbc:h2:mem:saleEdit;MODE=MySQL;DB_CLOSE_DELAY=-1")
            .applySetting("hibernate.hbm2ddl.auto", "create-drop").build();
        try {
            var sources = new MetadataSources(registry);
            var reader = new CachingMetadataReaderFactory();
            for (var resource : new PathMatchingResourcePatternResolver().getResources("classpath*:com/daccaauto/pos/entity/*.class")) {
                var metadata = reader.getMetadataReader(resource);
                if (metadata.getAnnotationMetadata().hasAnnotation(Entity.class.getName()))
                    sources.addAnnotatedClass(Class.forName(metadata.getClassMetadata().getClassName()));
            }
            try (var factory = sources.buildMetadata().buildSessionFactory(); var session = factory.openSession()) {
                var tx = session.beginTransaction();
                var customer = new CustomerEntity(); customer.setName("Test Customer"); session.persist(customer);
                var store = new StoreEntity(); store.setName("Test Store"); session.persist(store);
                var brand = new BrandEntity(); brand.setName("Test Brand"); session.persist(brand);
                var category = new ProductCategoryEntity(); category.setName("Test Category"); session.persist(category);
                var original = new ProductEntity(); original.setName("Original"); original.setPartNumber("ORIG");
                original.setCategory(category); original.setBrand(brand); session.persist(original);
                var added = new ProductEntity(); added.setName("New Product"); added.setPartNumber("NEW");
                added.setCategory(category); added.setBrand(brand); session.persist(added);
                var stock = new ProductStockEntity(); stock.setProduct(added); stock.setStore(store);
                stock.setQuantity(new BigDecimal("10")); session.persist(stock);
                var sale = new SaleEntity(); sale.setInvoiceNo("SALE-1000"); sale.setCustomer(customer); sale.setStore(store);
                sale.setSaleDate(LocalDate.now().minusMonths(2)); sale.setSaleType(SaleType.CREDIT_INSTALLMENT);
                sale.setVatMode(VatMode.INCLUSIVE); sale.setVatPercent(new BigDecimal("5"));
                sale.setSubTotal(new BigDecimal("9.52")); sale.setVatAmount(new BigDecimal("0.48"));
                sale.setTotal(new BigDecimal("10")); sale.setBalanceDue(new BigDecimal("10"));
                var line = new SaleLineEntity(); line.setSale(sale); line.setProduct(original);
                line.setQuantity(BigDecimal.ONE); line.setUnitPrice(BigDecimal.TEN); line.setLineTotal(BigDecimal.TEN);
                sale.getLines().add(line); session.persist(sale); tx.commit();
                Long saleId = sale.getId(), lineId = line.getId(), customerId = customer.getId();
                Long originalId = original.getId(), addedId = added.getId();
                Long version = sale.getVersion();
                session.clear(); tx = session.beginTransaction();
                var repos = new JpaRepositoryFactory(session);
                var service = new SaleMaintenanceService(repos.getRepository(SaleRepository.class), repos.getRepository(CustomerRepository.class),
                    repos.getRepository(ProductRepository.class), repos.getRepository(ProductStockRepository.class),
                    repos.getRepository(StockAdjustmentRepository.class), repos.getRepository(SalePaymentRepository.class),
                    repos.getRepository(SaleRevisionRepository.class), repos.getRepository(SaleReturnRepository.class),
                    repos.getRepository(CustomerProductPriceRepository.class));
                var request = new SaleEditRequest(); request.setVersion(version); request.setCustomerId(customerId);
                request.setSaleDate(sale.getSaleDate()); request.setVatMode(VatMode.INCLUSIVE);
                request.setLines(List.of(new SaleEditRequest.Line(lineId, originalId, BigDecimal.ONE, BigDecimal.TEN, PurchaseUnit.PC, 1),
                    new SaleEditRequest.Line(null, addedId, BigDecimal.ONE, new BigDecimal("5"), PurchaseUnit.PC, 1),
                    new SaleEditRequest.Line(null, addedId, BigDecimal.ONE, new BigDecimal("6"), PurchaseUnit.PC, 1)));
                service.edit(saleId, request, "test");
                tx.commit(); session.clear();
                var saved = session.find(SaleEntity.class, saleId);
                assertEquals(3, saved.getLines().size());
                assertEquals(0, new BigDecimal("21").compareTo(saved.getTotal()));
                assertTrue(saved.getLines().stream().allMatch(item -> item.getId() != null));
                assertEquals(0, new BigDecimal("8").compareTo(session.find(ProductStockEntity.class, stock.getId()).getQuantity()));
                assertEquals(1L, session.createQuery("select count(r) from SaleRevisionEntity r", Long.class).getSingleResult());
                assertEquals(2L, session.createQuery("select count(p) from CustomerProductPriceEntity p", Long.class).getSingleResult());
                var revision = session.createQuery("from SaleRevisionEntity", SaleRevisionEntity.class).getSingleResult();
                assertTrue(revision.getAfterSnapshot().length() > 255);
                assertTrue(revision.getAfterSnapshot().contains(addedId.toString()));

                tx = session.beginTransaction();
                String largeSnapshot = "{\"items\":[\"" + "Invoice audit data ".repeat(6000) + "\"]}";
                revision.setBeforeSnapshot(largeSnapshot); revision.setAfterSnapshot(largeSnapshot);
                tx.commit(); session.clear();
                var largeRevision = session.find(SaleRevisionEntity.class, revision.getId());
                assertEquals(largeSnapshot, largeRevision.getBeforeSnapshot());
                assertEquals(largeSnapshot, largeRevision.getAfterSnapshot());
            }
        } finally { StandardServiceRegistryBuilder.destroy(registry); }
    }

    @Test void mysqlMapsBothSnapshotColumnsToLongtext() throws Exception {
        var registry = new StandardServiceRegistryBuilder()
            .applySetting("hibernate.dialect", "org.hibernate.dialect.MySQLDialect")
            .applySetting("hibernate.boot.allow_jdbc_metadata_access", "false").build();
        try {
            var sources = new MetadataSources(registry);
            var reader = new CachingMetadataReaderFactory();
            for (var resource : new PathMatchingResourcePatternResolver().getResources("classpath*:com/daccaauto/pos/entity/*.class")) {
                var metadata = reader.getMetadataReader(resource);
                if (metadata.getAnnotationMetadata().hasAnnotation(Entity.class.getName()))
                    sources.addAnnotatedClass(Class.forName(metadata.getClassMetadata().getClassName()));
            }
            var metadata = sources.buildMetadata();
            var table = metadata.getEntityBinding(SaleRevisionEntity.class.getName()).getTable();
            for (String name : List.of("before_snapshot", "after_snapshot")) {
                assertEquals("longtext", table.getColumn(new org.hibernate.mapping.Column(name)).getSqlType(metadata).toLowerCase(java.util.Locale.ROOT));
            }
        } finally { StandardServiceRegistryBuilder.destroy(registry); }
    }
}
