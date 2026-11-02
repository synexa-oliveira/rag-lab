package br.com.synexa.raglab;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class RaglabApplication {

	public static void main(String[] args) {
		SpringApplication.run(RaglabApplication.class, args);
	}

}
