package com.kavika.estoque.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Se o banco MySQL estiver vazio (ex.: foi apagado/recriado) e existir um backup local em disco,
 * restaura os dados automaticamente na inicialização.
 */
@Component
@Order(1)
public class RestauracaoAutomatica implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(RestauracaoAutomatica.class);

    private final BackupService backup;

    public RestauracaoAutomatica(BackupService backup) {
        this.backup = backup;
    }

    @Override
    public void run(ApplicationArguments args) {
        Path arquivo = backup.arquivoUltimoBackup();
        if (!backup.bancoVazio() || !Files.exists(arquivo)) {
            return;
        }
        try {
            log.warn("Banco vazio e backup local encontrado em {}. Restaurando...", arquivo);
            var resultado = backup.restaurar(backup.ler(Files.readAllBytes(arquivo)));
            log.warn("Restauração automática concluída: {}", resultado);
        } catch (Exception ex) {
            log.error("Não foi possível restaurar o backup automaticamente: {}", ex.getMessage(), ex);
        }
    }
}
