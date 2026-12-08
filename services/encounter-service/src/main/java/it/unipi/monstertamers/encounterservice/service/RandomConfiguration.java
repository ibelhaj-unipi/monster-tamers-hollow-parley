package it.unipi.monstertamers.encounterservice.service;

import java.security.SecureRandom;
import java.util.random.RandomGenerator;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RandomConfiguration {

	@Bean
	RandomGenerator sightingRandom() {
		return new SecureRandom();
	}

}
