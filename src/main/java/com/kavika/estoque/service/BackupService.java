package com.kavika.estoque.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.kavika.estoque.config.KavikaProperties;
import com.kavika.estoque.domain.ComponenteReceita;
import com.kavika.estoque.domain.ConsumoInsumo;
import com.kavika.estoque.domain.LancamentoProducao;
import com.kavika.estoque.domain.Movimentacao;
import com.kavika.estoque.domain.Produto;
import com.kavika.estoque.dto.RelatorioPeriodo;
import com.kavika.estoque.dto.SnapshotBackup;
import com.kavika.estoque.dto.SnapshotBackup.ConsumoBackup;
import com.kavika.estoque.dto.SnapshotBackup.LancamentoBackup;
import com.kavika.estoque.dto.SnapshotBackup.MovimentacaoBackup;
import com.kavika.estoque.dto.SnapshotBackup.ProdutoBackup;
import com.kavika.estoque.dto.SnapshotBackup.ReceitaBackup;
import com.kavika.estoque.exception.NegocioException;
import com.kavika.estoque.repository.LancamentoRepository;
import com.kavika.estoque.repository.MovimentacaoRepository;
import com.kavika.estoque.repository.ProdutoRepository;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * Backup local no HD, independente do banco e do navegador:
 * <ul>
 *   <li>{@code backup/kavika-ultimo.json}: cópia integral atualizada a cada alteração (com pequeno atraso);</li>
 *   <li>{@code backup/snapshots/kavika-AAAA-MM-DD.json}: um snapshot por dia;</li>
 *   <li>{@code relatorios/relatorio-AAAA-MM-DD.xlsx}: planilha do dia;</li>
 *   <li>{@code relatorios/relatorio-completo.xlsx}: planilha com todo o histórico (ao fim do dia / sob demanda).</li>
 * </ul>
 * Se o banco estiver vazio ao iniciar e existir {@code kavika-ultimo.json}, os dados são restaurados sozinhos.
 */
@Service
public class BackupService {

    private static final Logger log = LoggerFactory.getLogger(BackupService.class);
    private static final DateTimeFormatter ARQUIVO_DATA = DateTimeFormatter.ISO_LOCAL_DATE;

    private final KavikaProperties props;
    private final ProdutoRepository produtos;
    private final LancamentoRepository lancamentos;
    private final MovimentacaoRepository movimentacoes;
    private final RelatorioService relatorios;
    private final ExcelExportService excel;
    private final ObjectMapper mapper;
    private final TransactionTemplate leitura;

    private final ScheduledExecutorService agendador = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "kavika-backup");
        t.setDaemon(true);
        return t;
    });
    private ScheduledFuture<?> pendente;
    private volatile LocalDateTime ultimoBackup;
    private volatile String ultimoErro;

    public BackupService(KavikaProperties props, ProdutoRepository produtos, LancamentoRepository lancamentos,
                         MovimentacaoRepository movimentacoes, RelatorioService relatorios, ExcelExportService excel,
                         ObjectMapper mapper, PlatformTransactionManager txManager) {
        this.props = props;
        this.produtos = produtos;
        this.lancamentos = lancamentos;
        this.movimentacoes = movimentacoes;
        this.relatorios = relatorios;
        this.excel = excel;
        this.mapper = mapper.copy().enable(SerializationFeature.INDENT_OUTPUT);
        this.leitura = new TransactionTemplate(txManager);
        this.leitura.setReadOnly(true);
    }

    // ------------------------------------------------------------------ pastas

    public Path pastaDados() {
        return Path.of(props.dataDir()).toAbsolutePath();
    }

    private Path pastaBackup() {
        return pastaDados().resolve("backup");
    }

    private Path pastaSnapshots() {
        return pastaBackup().resolve("snapshots");
    }

    private Path pastaRelatorios() {
        return pastaDados().resolve("relatorios");
    }

    public Path arquivoUltimoBackup() {
        return pastaBackup().resolve("kavika-ultimo.json");
    }

    // ------------------------------------------------------------------ gatilhos

    /** Agrupa várias alterações seguidas em um único backup. */
    @TransactionalEventListener(fallbackExecution = true)
    public synchronized void aoAlterarEstoque(EstoqueAlteradoEvent evento) {
        if (!props.backup().habilitado()) {
            return;
        }
        if (pendente != null) {
            pendente.cancel(false);
        }
        pendente = agendador.schedule(this::executarSilencioso, props.backup().atrasoSegundos(), TimeUnit.SECONDS);
    }

    /** Fechamento do dia: grava também a planilha completa com todo o histórico. */
    @Scheduled(cron = "0 55 23 * * *")
    public void backupDeFechamento() {
        if (props.backup().habilitado()) {
            executarSilencioso();
            gravarRelatorioCompleto();
        }
    }

    @PreDestroy
    void aoEncerrar() {
        synchronized (this) {
            if (pendente != null && !pendente.isDone()) {
                pendente.cancel(false);
                executarSilencioso(); // não perde a última alteração ao fechar o sistema
            }
        }
        agendador.shutdownNow();
    }

    private void executarSilencioso() {
        try {
            executar();
            ultimoErro = null;
        } catch (Exception ex) {
            ultimoErro = ex.getMessage();
            log.error("Falha no backup automático", ex);
        }
    }

    // ------------------------------------------------------------------ execução

    /** Grava JSON (último + do dia) e a planilha do dia. */
    public synchronized ResultadoBackup executar() {
        try {
            Files.createDirectories(pastaSnapshots());
            Files.createDirectories(pastaRelatorios());

            SnapshotBackup snapshot = leitura.execute(st -> gerarSnapshot());
            byte[] json = mapper.writeValueAsBytes(snapshot);
            gravarAtomico(arquivoUltimoBackup(), json);
            Path doDia = pastaSnapshots().resolve("kavika-" + LocalDate.now().format(ARQUIVO_DATA) + ".json");
            Files.write(doDia, json);

            LocalDate hoje = LocalDate.now();
            RelatorioPeriodo relatorio = relatorios.gerar(hoje, hoje);
            Path planilha = pastaRelatorios().resolve("relatorio-" + hoje.format(ARQUIVO_DATA) + ".xlsx");
            String avisoPlanilha = null;
            try {
                gravarAtomico(planilha, excel.gerar(relatorio));
            } catch (FileSystemException ex) {
                avisoPlanilha = "A planilha do dia está aberta em outro programa (ex.: Excel); o backup JSON foi salvo.";
                log.warn("{}: {}", avisoPlanilha, planilha);
            }

            limparAntigos();
            ultimoBackup = LocalDateTime.now();
            ultimoErro = avisoPlanilha;
            return new ResultadoBackup(ultimoBackup, arquivoUltimoBackup().toString(),
                    avisoPlanilha == null ? planilha.toString() : planilha + " (em uso)");
        } catch (IOException ex) {
            throw new NegocioException("Não foi possível gravar o backup em " + pastaDados() + ": " + ex.getMessage());
        }
    }

    public Path gravarRelatorioCompleto() {
        try {
            Files.createDirectories(pastaRelatorios());
            Path destino = pastaRelatorios().resolve("relatorio-completo.xlsx");
            gravarAtomico(destino, excel.gerar(relatorios.gerarCompleto()));
            return destino;
        } catch (IOException | RuntimeException ex) {
            log.error("Falha ao gravar o relatório completo", ex);
            return null;
        }
    }

    public StatusBackup status() {
        Path ultimo = arquivoUltimoBackup();
        return new StatusBackup(pastaDados().toString(), Files.exists(ultimo), ultimoBackup, ultimoErro,
                props.backup().habilitado());
    }

    public SnapshotBackup snapshotAtual() {
        return leitura.execute(st -> gerarSnapshot());
    }

    // ------------------------------------------------------------------ snapshot e restauração

    SnapshotBackup gerarSnapshot() {
        List<Produto> todosProdutos = produtos.listarTodosComReceita();
        List<ProdutoBackup> produtosBackup = todosProdutos.stream()
                .map(p -> new ProdutoBackup(p.getCodigo(), p.getNome(), p.getTipo(), p.getUnidade(),
                        p.getSaldoAtual(), p.getEstoqueMinimo(), p.isAtivo(), p.getCriadoEm(),
                        p.getReceita().stream()
                                .map(r -> new ReceitaBackup(r.getInsumo().getCodigo(), r.getQuantidadePorUnidade()))
                                .toList()))
                .toList();
        List<LancamentoBackup> lancamentosBackup = lancamentos.listarTodos().stream()
                .map(l -> new LancamentoBackup(l.getId(), l.getDataHora(), l.getItemCriado().getCodigo(),
                        l.getQuantidade(), l.getOperador(), l.getObservacao(), l.isAdicionouAoEstoque(),
                        l.getStatus(), l.getEstornadoEm(), l.getMotivoEstorno(),
                        l.getItens().stream()
                                .map(c -> new ConsumoBackup(c.getInsumo().getCodigo(), c.getQuantidade()))
                                .toList()))
                .toList();
        List<MovimentacaoBackup> movimentacoesBackup = movimentacoes.listarTodas().stream()
                .map(m -> new MovimentacaoBackup(m.getDataHora(), m.getProduto().getCodigo(), m.getTipo(),
                        m.getDelta(), m.getSaldoApos(), m.getObservacao(),
                        m.getLancamento() == null ? null : m.getLancamento().getId()))
                .toList();
        return new SnapshotBackup(SnapshotBackup.VERSAO_ATUAL, LocalDateTime.now(), produtosBackup,
                lancamentosBackup, movimentacoesBackup);
    }

    /** Restaura um snapshot. Só é permitido com o banco vazio, para nunca sobrescrever dados existentes. */
    @Transactional
    public ResultadoRestauracao restaurar(SnapshotBackup snap) {
        if (produtos.count() > 0) {
            throw new NegocioException("A restauração só é permitida com o banco vazio, para não sobrescrever "
                    + "dados existentes.");
        }
        if (snap == null || snap.produtos() == null) {
            throw new NegocioException("Arquivo de backup inválido.");
        }
        if (snap.versao() > SnapshotBackup.VERSAO_ATUAL) {
            throw new NegocioException("Backup gerado por uma versão mais nova do sistema (v" + snap.versao() + ").");
        }

        Map<String, Produto> porCodigo = new HashMap<>();
        for (ProdutoBackup pb : snap.produtos()) {
            Produto p = new Produto(pb.codigo(), pb.nome(), pb.tipo(), pb.unidade(), pb.estoqueMinimo());
            p.ajustarPara(pb.saldoAtual());
            if (!pb.ativo()) {
                p.inativar();
            }
            porCodigo.put(pb.codigo(), produtos.save(p));
        }
        for (ProdutoBackup pb : snap.produtos()) {
            if (pb.receita() == null || pb.receita().isEmpty()) {
                continue;
            }
            Produto item = porCodigo.get(pb.codigo());
            for (ReceitaBackup rb : pb.receita()) {
                item.adicionarComponente(obrigatorio(porCodigo, rb.insumoCodigo()), rb.quantidadePorUnidade());
            }
            produtos.save(item);
        }

        Map<Long, LancamentoProducao> lancamentosNovos = new HashMap<>();
        if (snap.lancamentos() != null) {
            for (LancamentoBackup lb : snap.lancamentos()) {
                LancamentoProducao l = new LancamentoProducao(obrigatorio(porCodigo, lb.itemCodigo()),
                        lb.quantidade(), lb.operador(), lb.observacao(), lb.dataHora(), lb.adicionouAoEstoque());
                for (ConsumoBackup cb : lb.itens()) {
                    l.adicionarConsumo(obrigatorio(porCodigo, cb.insumoCodigo()), cb.quantidade());
                }
                l.restaurarStatus(lb.status(), lb.estornadoEm(), lb.motivoEstorno());
                lancamentosNovos.put(lb.id(), lancamentos.save(l));
            }
        }
        int totalMovs = 0;
        if (snap.movimentacoes() != null) {
            for (MovimentacaoBackup mb : snap.movimentacoes()) {
                LancamentoProducao l = mb.lancamentoId() == null ? null : lancamentosNovos.get(mb.lancamentoId());
                movimentacoes.save(new Movimentacao(obrigatorio(porCodigo, mb.produtoCodigo()), mb.tipo(),
                        mb.delta(), mb.saldoApos(), mb.dataHora(), mb.observacao(), l));
                totalMovs++;
            }
        }
        log.info("Backup restaurado: {} produtos, {} lançamentos, {} movimentações.", porCodigo.size(),
                lancamentosNovos.size(), totalMovs);
        return new ResultadoRestauracao(porCodigo.size(), lancamentosNovos.size(), totalMovs);
    }

    /** Converte o conteúdo de um arquivo de backup em {@link SnapshotBackup}. */
    public SnapshotBackup ler(byte[] json) throws IOException {
        return mapper.readValue(json, SnapshotBackup.class);
    }

    public boolean bancoVazio() {
        return produtos.count() == 0;
    }

    private static Produto obrigatorio(Map<String, Produto> mapa, String codigo) {
        Produto p = mapa.get(codigo);
        if (p == null) {
            throw new NegocioException("Backup inconsistente: produto '" + codigo + "' não encontrado.");
        }
        return p;
    }

    // ------------------------------------------------------------------ arquivos

    private static void gravarAtomico(Path destino, byte[] conteudo) throws IOException {
        Path temp = destino.resolveSibling(destino.getFileName() + ".tmp");
        try {
            Files.write(temp, conteudo);
            try {
                Files.move(temp, destino, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException ex) {
                Files.move(temp, destino, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private void limparAntigos() {
        LocalDate limite = LocalDate.now().minusDays(props.backup().retencaoDias());
        for (Path pasta : List.of(pastaSnapshots(), pastaRelatorios())) {
            try (Stream<Path> arquivos = Files.list(pasta)) {
                arquivos.filter(a -> a.getFileName().toString().matches(".*\\d{4}-\\d{2}-\\d{2}\\.(json|xlsx)"))
                        .filter(a -> dataDoArquivo(a).isBefore(limite))
                        .forEach(a -> {
                            try {
                                Files.deleteIfExists(a);
                            } catch (IOException ex) {
                                log.warn("Não foi possível apagar {}", a, ex);
                            }
                        });
            } catch (IOException ex) {
                log.warn("Não foi possível limpar backups antigos em {}", pasta, ex);
            }
        }
    }

    private static LocalDate dataDoArquivo(Path arquivo) {
        String nome = arquivo.getFileName().toString();
        int fim = nome.lastIndexOf('.');
        return LocalDate.parse(nome.substring(fim - 10, fim), ARQUIVO_DATA);
    }

    // ------------------------------------------------------------------ resultados

    public record ResultadoBackup(LocalDateTime quando, String arquivoJson, String planilhaDoDia) {
    }

    public record ResultadoRestauracao(int produtos, int lancamentos, int movimentacoes) {
    }

    public record StatusBackup(String pasta, boolean existeBackup, LocalDateTime ultimoBackupNestaSessao,
                               String ultimoErro, boolean habilitado) {
    }
}
