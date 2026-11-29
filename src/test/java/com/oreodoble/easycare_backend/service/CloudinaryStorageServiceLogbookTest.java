package com.oreodoble.easycare_backend.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.cloudinary.Cloudinary;
import com.cloudinary.utils.ObjectUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class CloudinaryStorageServiceLogbookTest {

  private CloudinaryStorageService service;

  @BeforeEach
  void setUp() {
    Cloudinary cloudinary =
        new Cloudinary(
            ObjectUtils.asMap("cloud_name", "demo", "api_key", "123456", "api_secret", "secret"));
    service = new CloudinaryStorageService(cloudinary);
  }

  @Test
  void toDeliveryUrl_doesNotDuplicatePdfExtensionForRawAssets() {
    String stored = "cloudinary:raw:authenticated:logbook-attachments/elderly-1/att-1.pdf:pdf";

    String deliveryUrl = service.toDeliveryUrl(stored);

    assertThat(deliveryUrl).contains("/raw/authenticated/s--");
    assertThat(deliveryUrl).endsWith("/logbook-attachments/elderly-1/att-1.pdf");
    assertThat(deliveryUrl).doesNotEndWith(".pdf.pdf");
  }

  @Test
  void toDeliveryUrl_keepsExtensionForAuthenticatedImages() {
    String stored = "cloudinary:image:authenticated:logbook-attachments/elderly-1/att-2:jpg";

    String deliveryUrl = service.toDeliveryUrl(stored);

    assertThat(deliveryUrl).contains("/image/authenticated/s--");
    assertThat(deliveryUrl).endsWith("/logbook-attachments/elderly-1/att-2.jpg");
  }
}
