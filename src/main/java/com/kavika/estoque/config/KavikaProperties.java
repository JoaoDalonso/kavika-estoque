package com.kavika.estoque.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Configurações da aplicação (prefixo {@code kavika} no application.yml).
 *
 * @param permitirSaldoNegativo se {@code true}, a produção é aceita mesmo sem saldo registrado
 *                              (o saldo fica negativo e é destacado como alerta)
 * @param dataDir               pasta no HD onde ficam backups e relatórios
 * @param abrirNavegador        abre o navegador padrão ao iniciar
 * @param backup                configurações do backup automático local
 */
@ConfigurationProperties(prefix = "kavika")
public record KavikaProperties(
        @DefaultValue("true") boolean permitirSaldoNegativo,
        String dataDir,
        @DefaultValue("true") boolean abrirNavegador,
        @DefaultValue Backup backup) {

    /**
     * @param habilitado      liga/desliga o backup automático
     * @param retencaoDias    dias de histórico mantidos nas pastas de snapshots e relatórios diários
     * @param atrasoSegundos  espera após a última alteração antes de gravar o backup (agrupa rajadas)
     */
    public record Backup(
            @DefaultValue("true") boolean habilitado,
            @DefaultValue("90") int retencaoDias,
            @DefaultValue("3") int atrasoSegundos) {
    }
}
