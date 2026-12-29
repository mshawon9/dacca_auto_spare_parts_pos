package com.daccaauto.pos.service.serviceImpl;

import com.daccaauto.pos.entity.ProductCategoryEntity;
import com.daccaauto.pos.entity.ProductEntity;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SaleInvoiceCategoryTest {

    @Test
    void includesCategoryOnlyWhenEnabled() {
        ProductCategoryEntity category = new ProductCategoryEntity();
        category.setName("Brake Pad");
        category.setHideInInvoice(false);

        ProductEntity product = new ProductEntity();
        product.setCategory(category);
        product.setName("Ceramic");

        assertEquals("BRAKE PAD | Ceramic", SaleInvoicePdfServiceImpl.buildProductDescription(product));

        category.setHideInInvoice(true);
        assertEquals("Ceramic", SaleInvoicePdfServiceImpl.buildProductDescription(product));
    }

    @Test
    void avoidsDuplicateCategoryName() {
        ProductCategoryEntity category = new ProductCategoryEntity();
        category.setName("Oil Filter");
        category.setHideInInvoice(false);

        ProductEntity product = new ProductEntity();
        product.setCategory(category);
        product.setName("OIL FILTER");

        assertEquals("OIL FILTER", SaleInvoicePdfServiceImpl.buildProductDescription(product));
    }
}
