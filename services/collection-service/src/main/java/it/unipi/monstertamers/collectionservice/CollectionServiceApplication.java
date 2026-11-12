package it.unipi.monstertamers.collectionservice;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

import it.unipi.monstertamers.collectionservice.config.CatalogueLimits;

@SpringBootApplication
@EnableConfigurationProperties({CatalogueLimits.class})
public class CollectionServiceApplication {

	public static void main(String[] args) {
		SpringApplication.run(CollectionServiceApplication.class, args);
	}

}
