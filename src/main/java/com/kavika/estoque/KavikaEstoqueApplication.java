package com.kavika.estoque;

import com.kavika.estoque.config.BancoLocalBootstrap;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Sistema local de controle de estoque e produção diária da Kavika.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
@EnableScheduling
public class KavikaEstoqueApplication {

    public static void main(String[] args) {
        BancoLocalBootstrap.garantirMySqlLocalAtivo();
        SpringApplication.run(KavikaEstoqueApplication.class, args);
    }
}
