package com.kavika.estoque.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/**
 * Garante que o MySQL/MariaDB local esteja ativo antes da inicialização do Spring Data/Flyway.
 * Só atua quando o host configurado é local e a porta ainda não está respondendo; se este processo
 * subir o {@code mysqld}, encerra-o de forma limpa ao fechar a aplicação.
 */
public final class BancoLocalBootstrap {

    private static final Logger log = LoggerFactory.getLogger(BancoLocalBootstrap.class);
    private static final int TIMEOUT_CONEXAO_MS = 400;
    private static final int ESPERA_INICIO_SEGUNDOS = 30;

    private BancoLocalBootstrap() {
    }

    public static void garantirMySqlLocalAtivo() {
        if ("false".equalsIgnoreCase(prop("kavika.auto-mysql", "true"))) {
            return;
        }
        String host = prop("kavika.db.host", "localhost");
        int porta = inteiro(prop("kavika.db.port", "3306"), 3306);
        if (!ehHostLocal(host) || portaAberta(host, porta, TIMEOUT_CONEXAO_MS)) {
            return;
        }

        Path mysqld = localizarMysqld();
        if (mysqld == null) {
            log.warn("MySQL não está respondendo em {}:{} e nenhuma instalação local do XAMPP foi encontrada.",
                    host, porta);
            return;
        }

        iniciarMysqld(mysqld, host, porta);
    }

    static boolean ehHostLocal(String host) {
        if (host == null) {
            return false;
        }
        String normalizado = host.trim().toLowerCase(Locale.ROOT);
        return normalizado.equals("localhost") || normalizado.equals("127.0.0.1") || normalizado.equals("::1");
    }

    static boolean portaAberta(String host, int porta, int timeoutMs) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, porta), timeoutMs);
            return true;
        } catch (IOException ex) {
            return false;
        }
    }

    private static Path localizarMysqld() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (!os.contains("win")) {
            return null;
        }
        Path xampp = Path.of("C:\\xampp\\mysql\\bin\\mysqld.exe");
        return Files.isRegularFile(xampp) ? xampp : null;
    }

    private static void iniciarMysqld(Path mysqld, String host, int porta) {
        Path binDir = mysqld.getParent();
        Path myIni = binDir.resolve("my.ini");
        List<String> cmd = new ArrayList<>();
        cmd.add(mysqld.toString());
        if (Files.isRegularFile(myIni)) {
            cmd.add("--defaults-file=" + myIni);
        }
        cmd.add("--standalone");
        cmd.add("--console");

        try {
            Path logDir = Path.of(prop("kavika.data-dir", System.getProperty("user.home") + "/KavikaEstoque"), "logs");
            Files.createDirectories(logDir);
            Path logArquivo = logDir.resolve("mysql-local.log");

            log.info("MySQL local parado em {}:{}. Iniciando {}...", host, porta, mysqld);
            Process processo = new ProcessBuilder(cmd)
                    .directory(binDir.toFile())
                    .redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.appendTo(logArquivo.toFile()))
                    .start();

            long limite = System.nanoTime() + TimeUnit.SECONDS.toNanos(ESPERA_INICIO_SEGUNDOS);
            while (System.nanoTime() < limite) {
                if (portaAberta(host, porta, TIMEOUT_CONEXAO_MS)) {
                    log.info("MySQL local pronto na porta {}.", porta);
                    registrarEncerramentoLimpo(binDir, host, porta, processo);
                    return;
                }
                if (!processo.isAlive()) {
                    log.error("O processo mysqld encerrou prematuramente (código {}). Veja {}.",
                            processo.exitValue(), logArquivo);
                    return;
                }
                Thread.sleep(500);
            }
            log.warn("Tempo esgotado aguardando o MySQL responder na porta {}.", porta);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        } catch (IOException ex) {
            log.error("Não foi possível iniciar o MySQL local: {}", ex.getMessage());
        }
    }

    private static void registrarEncerramentoLimpo(Path binDir, String host, int porta, Process mysqldProcesso) {
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            if (!mysqldProcesso.isAlive()) {
                return;
            }
            Path mysqladmin = binDir.resolve("mysqladmin.exe");
            if (Files.isRegularFile(mysqladmin)) {
                try {
                    List<String> cmd = new ArrayList<>();
                    cmd.add(mysqladmin.toString());
                    cmd.add("-h");
                    cmd.add(host);
                    cmd.add("-P");
                    cmd.add(String.valueOf(porta));
                    cmd.add("-u");
                    cmd.add(prop("kavika.db.user", "root"));
                    String senha = prop("kavika.db.password", "");
                    if (!senha.isEmpty()) {
                        cmd.add("-p" + senha);
                    }
                    cmd.add("shutdown");
                    Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
                    p.waitFor(5, TimeUnit.SECONDS);
                    mysqldProcesso.waitFor(5, TimeUnit.SECONDS);
                } catch (Exception ex) {
                    log.debug("Falha ao encerrar mysqld via mysqladmin: {}", ex.getMessage());
                }
            }
            if (mysqldProcesso.isAlive()) {
                mysqldProcesso.destroy();
            }
        }, "kavika-mysql-shutdown"));
    }

    private static String prop(String nome, String padrao) {
        String valor = System.getProperty(nome);
        return (valor == null || valor.isBlank()) ? padrao : valor.trim();
    }

    private static int inteiro(String texto, int padrao) {
        try {
            return Integer.parseInt(texto);
        } catch (NumberFormatException ex) {
            return padrao;
        }
    }
}
