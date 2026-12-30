package com.daccaauto.pos.service;

import com.daccaauto.pos.repository.ProductRepository;
import com.daccaauto.pos.repository.ProductSupplierRepository;
import jakarta.persistence.Entity;
import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.core.type.classreading.CachingMetadataReaderFactory;
import org.springframework.data.jpa.repository.Query;

class InvoiceMatchingQueryTest {
    @Test void validatesAliasAndAlternativePartQueriesWithoutConnectingToDatabase() throws Exception {
        var registry = new StandardServiceRegistryBuilder()
            .applySetting("hibernate.dialect", "org.hibernate.dialect.MySQLDialect")
            .applySetting("hibernate.boot.allow_jdbc_metadata_access", "false")
            .applySetting("hibernate.hbm2ddl.auto", "none").build();
        try {
            var sources = new MetadataSources(registry);
            var reader = new CachingMetadataReaderFactory();
            for (var resource : new PathMatchingResourcePatternResolver().getResources("classpath*:com/daccaauto/pos/entity/*.class")) {
                var metadata = reader.getMetadataReader(resource);
                if (metadata.getAnnotationMetadata().hasAnnotation(Entity.class.getName())) sources.addAnnotatedClass(Class.forName(metadata.getClassMetadata().getClassName()));
            }
            try (var factory = sources.buildMetadata().buildSessionFactory(); var session = factory.openSession()) {
                for (var type : new Class<?>[]{ProductRepository.class, ProductSupplierRepository.class, com.daccaauto.pos.repository.SaleRepository.class, com.daccaauto.pos.repository.CustomerRepository.class}) {
                    for (var method : type.getMethods()) {
                        var query = method.getAnnotation(Query.class);
                        if (query != null && (type == com.daccaauto.pos.repository.SaleRepository.class || type == com.daccaauto.pos.repository.CustomerRepository.class || method.getName().equals("matchInvoicePart") || method.getName().startsWith("matchInvoiceSupplier") || method.getName().equals("matchInvoiceContainedName"))) {
                            session.createQuery(query.value(), Object.class);
                            if (!query.countQuery().isBlank()) session.createQuery(query.countQuery(), Object.class);
                        }
                    }
                }
            }
        } finally { StandardServiceRegistryBuilder.destroy(registry); }
    }
}
