package com.example.demo;

import java.math.BigDecimal;

import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.annotation.Bean;

import com.example.demo.dao.VehicleRepository;
import com.example.demo.model.Vehicle;

@SpringBootApplication
@EnableDiscoveryClient
@EnableFeignClients
public class VehicelserviceApplication {

	public static void main(String[] args) {
		SpringApplication.run(VehicelserviceApplication.class, args);
	}

	@Bean
	CommandLineRunner seedVehicles(VehicleRepository repository) {
		return args -> {
			if (repository.count() == 0) {
				Vehicle go = new Vehicle();
				go.setVehicleName("Neo Go");
				go.setModel("Model G");
				go.setType("go");
				go.setDailyFee(new BigDecimal("1500.00"));
				repository.save(go);

				Vehicle comfort = new Vehicle();
				comfort.setVehicleName("Neo Comfort");
				comfort.setModel("Model C");
				comfort.setType("comfort");
				comfort.setDailyFee(new BigDecimal("2500.00"));
				repository.save(comfort);

				Vehicle black = new Vehicle();
				black.setVehicleName("Neo Black");
				black.setModel("Model B");
				black.setType("black");
				black.setDailyFee(new BigDecimal("4500.00"));
				repository.save(black);

				System.out.println("Seeded 3 initial vehicles (INR): go, comfort, black");
			}
		};
	}
}
