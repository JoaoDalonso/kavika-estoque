package com.kavika.estoque.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.util.Locale;

/** Abre o sistema no navegador padrão assim que o servidor local estiver pronto. */
@Component
public class AbrirNavegador {

    private static final Logger log = LoggerFactory.getLogger(AbrirNavegador.class);

    private final KavikaProperties props;
    private final Environment env;

    public AbrirNavegador(KavikaProperties props, Environment env) {
        this.props = props;
        this.env = env;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void abrir() {
        String url = "http://localhost:" + env.getProperty("local.server.port", env.getProperty("server.port", "8085"));
        log.info("Kavika Estoque disponível em {} (dados em {})", url, props.dataDir());
        if (!props.abrirNavegador()) {
            return;
        }
        try {
            String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
            ProcessBuilder pb;
            if (os.contains("win")) {
                pb = new ProcessBuilder("rundll32", "url.dll,FileProtocolHandler", url);
            } else if (os.contains("mac")) {
                pb = new ProcessBuilder("open", url);
            } else {
                pb = new ProcessBuilder("xdg-open", url);
            }
            pb.start();
        } catch (Exception ex) {
            log.warn("Não foi possível abrir o navegador automaticamente. Acesse {}", url);
        }
    }
}
