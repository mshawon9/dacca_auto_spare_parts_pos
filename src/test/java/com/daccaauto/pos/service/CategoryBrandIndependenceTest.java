package com.daccaauto.pos.service;

import com.daccaauto.pos.controller.LookupApiController;
import com.daccaauto.pos.controller.ProductCategoryController;
import com.daccaauto.pos.dto.brand.BrandResponse;
import com.daccaauto.pos.dto.category.*;
import com.daccaauto.pos.dto.product.*;
import com.daccaauto.pos.entity.*;
import com.daccaauto.pos.repository.*;
import com.daccaauto.pos.service.serviceImpl.ProductCategoryServiceImpl;
import com.daccaauto.pos.service.serviceImpl.ProductServiceImpl;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockServletContext;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.support.GenericWebApplicationContext;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.spring6.templateresolver.SpringResourceTemplateResolver;
import org.thymeleaf.spring6.view.ThymeleafViewResolver;
import java.lang.reflect.Proxy;
import java.util.*;
import java.util.function.BiFunction;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

class CategoryBrandIndependenceTest {
    @SuppressWarnings("unchecked")
    private static <T> T stub(Class<T> type, BiFunction<String, Object[], Object> handler) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (proxy, method, args) -> handler.apply(method.getName(), args));
    }

    private static <T> T empty(Class<T> type) {
        return stub(type, (method, args) -> {
            if (method.startsWith("findBy") || method.startsWith("findFirst") || method.equals("findSelectedSimilarity")) {
                if (method.startsWith("findFirst")) return null;
                if (method.contains("OrderBy") || method.contains("WithApplication")) return List.of();
                return Optional.empty();
            }
            if (method.startsWith("find")) return List.of();
            if (method.startsWith("exists")) return false;
            if (method.startsWith("count")) return 0L;
            if (method.equals("save")) return args[0];
            return null;
        });
    }

    @Test void createAndEditAllowAnyCategoryBrandCombination() {
        var category = new ProductCategoryEntity(); category.setId(1L); category.setName("FILTERS");
        var brand = new BrandEntity(); brand.setId(2L); brand.setName("ACME");
        var saved = new ProductEntity[1];
        var service = new ProductServiceImpl(empty(ProductApplicationRepository.class),
            stub(ProductCategoryRepository.class, (method, args) -> Optional.of(category)),
            stub(BrandRepository.class, (method, args) -> Optional.of(brand)), empty(VehicleApplicationRepository.class),
            stub(ProductRepository.class, (method, args) -> switch (method) {
                case "save" -> { saved[0] = (ProductEntity) args[0]; saved[0].setId(10L); yield saved[0]; }
                case "findById" -> Optional.of(saved[0]);
                case "findAllById" -> List.of();
                case "existsByNormalizedPartNumber" -> "EMESTK".equals(args[0]);
                default -> false;
            }), empty(ProductSimilarityRepository.class),
            stub(ProductGroupRepository.class, (method, args) -> method.equals("save") ? args[0] : Optional.empty()),
            null, empty(ProductStockRepository.class), empty(StockAdjustmentRepository.class),
            empty(ProductPriceHistoryRepository.class), empty(ProductAlternativePartNumberRepository.class));
        var create = new ProductCreateRequest(); create.setName("Oil Filter"); create.setPartNumber("OF-1");
        create.setBarcode("BC-1"); create.setCategoryId(1L); create.setBrandId(2L);
        assertEquals(2L, service.create(create).brandId());
        category.setId(3L); category.setName("ENGINE PARTS"); brand.setId(4L); brand.setName("OTHER BRAND");
        var update = new ProductUpdateRequest(); update.setName("Oil Filter"); update.setPartNumber("OF-1");
        update.setBarcode("BC-1"); update.setCategoryId(3L); update.setBrandId(4L);
        var result = service.update(10L, update);
        assertEquals(3L, result.categoryId()); assertEquals(4L, result.brandId());
        create.setName("Emergency Sticker"); create.setPartNumber("");
        var generated = service.create(create);
        assertEquals("EME-STK-2", generated.partNumber());
        update.setName("Renamed Sticker"); update.setPartNumber("");
        assertEquals("EME-STK-2", service.update(10L, update).partNumber());
    }

    @Test void categoryCreateAndEditNeverReadOrWriteBrandMappings() {
        var category = new ProductCategoryEntity(); category.setId(1L); category.setName("FILTERS");
        var service = new ProductCategoryServiceImpl(stub(ProductCategoryRepository.class, (method, args) -> switch (method) {
            case "save" -> args[0]; case "findById" -> Optional.of(category); default -> false;
        }), stub(BrandCategoryRepository.class, (method, args) -> { throw new AssertionError("Unexpected brand mapping: " + method); }));
        var create = new ProductCategoryCreateRequest(); create.setName("FILTERS");
        assertEquals("FILTERS", service.create(create).name());
        var update = new ProductCategoryUpdateRequest(); update.setName("ENGINE PARTS");
        assertEquals("ENGINE PARTS", service.update(1L, update).name());
    }

    @Test void lookupReturnsAllBrandsWithoutACategory() {
        var brands = List.of(new BrandResponse(2L, "ACME", null, true), new BrandResponse(3L, "OTHER", null, true));
        var controller = new LookupApiController(stub(BrandService.class, (method, args) -> brands), null, null);
        assertEquals(brands, controller.getBrands());
    }

    @Test void deletingUnusedBrandCleansLegacyLinksButProductsStillProtectDeletion() {
        var brand = new BrandEntity(); brand.setId(2L); brand.setName("ACME");
        boolean[] state = {false, false};
        var service = new com.daccaauto.pos.service.serviceImpl.BrandServiceImpl(
            stub(BrandRepository.class, (method, args) -> {
                if (method.equals("findById")) return Optional.of(brand);
                if (method.equals("delete")) assertTrue(state[0], "Clean legacy links before deleting the brand");
                if (method.equals("flush") && state[1]) throw new org.springframework.dao.DataIntegrityViolationException("Product reference");
                return null;
            }), stub(BrandCategoryRepository.class, (method, args) -> {
                assertEquals("deleteByBrand_Id", method); assertEquals(2L, args[0]); state[0] = true; return 1L;
            }));
        service.delete(2L);
        state[1] = true;
        var error = assertThrows(com.daccaauto.pos.exception.DuplicateResourceException.class, () -> service.delete(2L));
        assertTrue(error.getMessage().contains("products are using it"));
    }

    @Test void categoryPagesRenderWithoutBrandPanelsAndQuickCreateWorks() throws Exception {
        var category = new ProductCategoryResponse(1L, "FILTERS", "Engine filters", false, true);
        var controller = new ProductCategoryController(stub(ProductCategoryService.class, (method, args) -> method.equals("getAll") ? List.of(category) : category));
        try (var context = new GenericWebApplicationContext()) {
            context.setServletContext(new MockServletContext()); context.refresh();
            var templates = new SpringResourceTemplateResolver(); templates.setApplicationContext(context);
            templates.setPrefix("classpath:/templates/"); templates.setSuffix(".html"); templates.setTemplateMode("HTML");
            var engine = new SpringTemplateEngine(); engine.setTemplateResolver(templates);
            var views = new ThymeleafViewResolver(); views.setTemplateEngine(engine);
            var mvc = MockMvcBuilders.standaloneSetup(controller).setViewResolvers(views).build();
            for (String path : List.of("/categories", "/categories/1")) {
                var result = mvc.perform(get(path)).andReturn();
                assertEquals(200, result.getResponse().getStatus());
                String html = result.getResponse().getContentAsString();
                assertTrue(html.contains("FILTERS")); assertFalse(html.contains("brandIds")); assertFalse(html.contains("Mapped Brands"));
            }
            var result = mvc.perform(post("/categories/quick-create").contentType("application/json").content("{\"name\":\"FILTERS\",\"active\":true}")).andReturn();
            assertEquals(200, result.getResponse().getStatus()); assertTrue(result.getResponse().getContentAsString().contains("FILTERS"));
            assertEquals(400, mvc.perform(post("/categories/quick-create").contentType("application/json").content("{\"name\":\"\"}")).andReturn().getResponse().getStatus());
        }
    }
}
