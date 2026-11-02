package br.com.synexa.raglab;

import org.springframework.boot.SpringApplication;

public class TestRaglabApplication {

	public static void main(String[] args) {
		SpringApplication.from(RaglabApplication::main).with(TestcontainersConfiguration.class).run(args);
	}

}
