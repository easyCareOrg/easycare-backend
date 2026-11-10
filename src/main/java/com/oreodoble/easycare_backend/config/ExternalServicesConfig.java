package com.oreodoble.easycare_backend.config;

import com.cloudinary.Cloudinary;
import com.cloudinary.utils.ObjectUtils;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.reactive.function.client.ExchangeStrategies;
import org.springframework.web.reactive.function.client.WebClient;

@Configuration
@EnableConfigurationProperties({CloudinaryProperties.class, GroqProperties.class})
public class ExternalServicesConfig {

  @Bean
  public Cloudinary cloudinary(CloudinaryProperties properties) {
    return new Cloudinary(
        ObjectUtils.asMap(
            "cloud_name", properties.cloudName(),
            "api_key", properties.apiKey(),
            "api_secret", properties.apiSecret(),
            "secure", true));
  }

  @Bean
  public WebClient.Builder webClientBuilder() {
    // Audios de handover pueden superar el buffer por defecto de WebClient (256KB)
    ExchangeStrategies strategies =
        ExchangeStrategies.builder()
            .codecs(configurer -> configurer.defaultCodecs().maxInMemorySize(25 * 1024 * 1024))
            .build();
    return WebClient.builder().exchangeStrategies(strategies);
  }
}
