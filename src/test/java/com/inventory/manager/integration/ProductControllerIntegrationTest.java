package com.inventory.manager.integration;

import com.inventory.manager.dto.ProductRequestDto;
import com.inventory.manager.entity.Category;
import com.inventory.manager.entity.Product;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MvcResult;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ProductControllerIntegrationTest extends AbstractIntegrationTest {

    @Test
    void getAllProducts_returns401_whenUnauthenticated() throws Exception {
        mockMvc.perform(get("/api/products"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void createProduct_returns201_forManager_403ForUser_409ForDuplicateSku_404ForMissingCategory() throws Exception {
        String managerToken = loginAndGetToken("manager", "manager123");
        String userToken = registerAndGetToken("prod_user", "prod_user@example.com", "password123");
        Category category = categoryRepository.save(new Category(null, "Electronics", "Gadgets"));

        ProductRequestDto request = new ProductRequestDto("Laptop", "SKU-100", new BigDecimal("1200.00"), 10, category.getId());

        mockMvc.perform(post("/api/products")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/products")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Laptop"))
                .andExpect(jsonPath("$.sku").value("SKU-100"))
                .andExpect(jsonPath("$.stockQuantity").value(10));

        // Duplicate SKU -> 409
        mockMvc.perform(post("/api/products")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));

        // Missing category -> 404
        ProductRequestDto missingCategoryReq = new ProductRequestDto("Mouse", "SKU-101", new BigDecimal("25.00"), 5, 99999L);
        mockMvc.perform(post("/api/products")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(missingCategoryReq)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void createProduct_returns400_whenValidationFails() throws Exception {
        String adminToken = loginAndGetToken("admin", "admin123");
        Category category = categoryRepository.save(new Category(null, "Electronics", "Gadgets"));

        ProductRequestDto invalid = new ProductRequestDto("", "", new BigDecimal("-5.00"), -1, category.getId());

        mockMvc.perform(post("/api/products")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalid)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void filterAndQueryProducts_returnExpectedResults_and400OnInvalidSort() throws Exception {
        String userToken = registerAndGetToken("filter_user", "filter_user@example.com", "password123");
        Category electronics = categoryRepository.save(new Category(null, "Electronics", "Gadgets"));
        Category books = categoryRepository.save(new Category(null, "Books", "Reading"));

        Product laptop = productRepository.save(new Product(null, "Gaming Laptop", "SKU-L1", new BigDecimal("1500.00"), 10, null, electronics));
        productRepository.save(new Product(null, "USB Cable", "SKU-C1", new BigDecimal("10.00"), 2, null, electronics));
        productRepository.save(new Product(null, "Java Book", "SKU-B1", new BigDecimal("45.00"), 30, null, books));

        mockMvc.perform(get("/api/products")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
                        .param("name", "laptop")
                        .param("minPrice", "1000"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].sku").value("SKU-L1"));

        mockMvc.perform(get("/api/products/{id}", laptop.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Gaming Laptop"));

        mockMvc.perform(get("/api/products/{id}", 99999L)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/products/low-stock")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
                        .param("threshold", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].sku").value("SKU-C1"));

        mockMvc.perform(get("/api/products/low-stock")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
                        .param("threshold", "-1"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        mockMvc.perform(get("/api/products/category/{categoryId}", books.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].sku").value("SKU-B1"));

        mockMvc.perform(get("/api/products/category/{categoryId}", 99999L)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/products")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
                        .param("sort", "nonExistentField"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void updateRestockAndDeleteProduct_enforceRolesAndBusinessRules() throws Exception {
        String adminToken = loginAndGetToken("admin", "admin123");
        String managerToken = loginAndGetToken("manager", "manager123");
        String userToken = registerAndGetToken("stock_user", "stock_user@example.com", "password123");

        Category category = categoryRepository.save(new Category(null, "Peripherals", "Accessories"));
        Product product = productRepository.save(new Product(null, "Keyboard", "SKU-K1", new BigDecimal("80.00"), 5, null, category));

        // Update -> 200 for manager, 403 for user
        ProductRequestDto updateReq = new ProductRequestDto("Mechanical Keyboard", "SKU-K1", new BigDecimal("95.00"), 5, category.getId());
        mockMvc.perform(put("/api/products/{id}", product.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateReq)))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/api/products/{id}", product.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Mechanical Keyboard"))
                .andExpect(jsonPath("$.price").value(95.00));

        // Restock -> 400 on <= 0, 200 on > 0
        mockMvc.perform(patch("/api/products/{id}/restock", product.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + managerToken)
                        .param("quantity", "0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        mockMvc.perform(patch("/api/products/{id}/restock", product.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + managerToken)
                        .param("quantity", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stockQuantity").value(15));

        // Delete -> 403 for manager, 204 for admin, 404 after deletion
        mockMvc.perform(delete("/api/products/{id}", product.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + managerToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/products/{id}", product.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isNoContent());

        mockMvc.perform(delete("/api/products/{id}", product.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isNotFound());
    }

    @Test
    void exportProductsCsv_returnsFilteredCsvAttachment() throws Exception {
        String userToken = registerAndGetToken("csv_prod_user", "csv_prod@example.com", "password123");
        Category electronics = categoryRepository.save(new Category(null, "Electronics", "Devices"));
        productRepository.save(new Product(null, "Gaming Mouse", "SKU-GM-1", new BigDecimal("49.99"), 20, null, electronics));
        productRepository.save(new Product(null, "Desk Lamp", "SKU-DL-1", new BigDecimal("25.00"), 12, null, electronics));

        mockMvc.perform(get("/api/products/export")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
                        .param("name", "Mouse"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, containsString("products.csv")))
                .andExpect(content().contentTypeCompatibleWith("text/csv"))
                .andExpect(content().string(containsString("SKU-GM-1")))
                .andExpect(content().string(not(containsString("SKU-DL-1"))));
    }

    @Test
    void uploadServeCacheAndDeleteProductImage_enforcesRolesValidatesFormatAndSupportsEtag304() throws Exception {
        String managerToken = loginAndGetToken("manager", "manager123");
        String userToken = registerAndGetToken("img_user", "img_user@example.com", "password123");

        Category category = categoryRepository.save(new Category(null, "Cameras", "Optics"));
        Product product = productRepository.save(
                new Product(null, "4K Webcam", "SKU-CAM-1", new BigDecimal("129.99"), 10, null, category)
        );

        BufferedImage img = new BufferedImage(32, 32, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.CYAN);
        g.fillRect(0, 0, 32, 32);
        g.dispose();
        ByteArrayOutputStream pngOut = new ByteArrayOutputStream();
        ImageIO.write(img, "png", pngOut);

        MockMultipartFile validPng = new MockMultipartFile("file", "webcam.png", "image/png", pngOut.toByteArray());
        MockMultipartFile evilSvg = new MockMultipartFile(
                "file", "xss.svg", "image/svg+xml", "<svg onload='alert(1)'/>".getBytes(StandardCharsets.UTF_8)
        );

        // USER cannot upload -> 403
        mockMvc.perform(multipart("/api/products/{id}/image", product.getId())
                        .file(validPng)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isForbidden());

        // SVG rejected by magic-byte check -> 400
        mockMvc.perform(multipart("/api/products/{id}/image", product.getId())
                        .file(evilSvg)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + managerToken))
                .andExpect(status().isBadRequest());

        // MANAGER uploads valid PNG -> 200 with imageUrl
        mockMvc.perform(multipart("/api/products/{id}/image", product.getId())
                        .file(validPng)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.imageUrl", containsString("/api/products/" + product.getId() + "/image?v=")));

        // Public GET serves image bytes with ETag and immutable Cache-Control without auth header
        MvcResult getResult = mockMvc.perform(get("/api/products/{id}/image", product.getId()))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_PNG))
                .andExpect(header().exists(HttpHeaders.ETAG))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("immutable")))
                .andReturn();

        String etag = getResult.getResponse().getHeader(HttpHeaders.ETAG);

        // Conditional GET with matching If-None-Match returns 304 Not Modified
        mockMvc.perform(get("/api/products/{id}/image", product.getId())
                        .header(HttpHeaders.IF_NONE_MATCH, etag))
                .andExpect(status().isNotModified());

        // MANAGER deletes product image -> imageUrl cleared and GET returns 404
        mockMvc.perform(delete("/api/products/{id}/image", product.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + managerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.imageUrl").isEmpty());

        mockMvc.perform(get("/api/products/{id}/image", product.getId()))
                .andExpect(status().isNotFound());
    }
}
