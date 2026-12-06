package com.quickcart;

import com.quickcart.config.JwtProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

@SpringBootApplication
@EnableConfigurationProperties(JwtProperties.class)
public class QuickcartApplication {

	public static void main(String[] args) {
		SpringApplication.run(QuickcartApplication.class, args);
	}

}
