package com.kavika.estoque.web;

import com.kavika.estoque.dto.SnapshotBackup;
import com.kavika.estoque.exception.NegocioException;
import com.kavika.estoque.service.BackupService;
import com.kavika.estoque.service.BackupService.ResultadoBackup;
import com.kavika.estoque.service.BackupService.ResultadoRestauracao;
import com.kavika.estoque.service.BackupService.StatusBackup;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

@RestController
@RequestMapping("/api/backup")
public class BackupController {

    private final BackupService backup;

    public BackupController(BackupService backup) {
        this.backup = backup;
    }

    @GetMapping("/status")
    public StatusBackup status() {
        return backup.status();
    }

    /** Força um backup imediato no HD. */
    @PostMapping("/agora")
    public ResultadoBackup agora() {
        ResultadoBackup resultado = backup.executar();
        backup.gravarRelatorioCompleto();
        return resultado;
    }

    /** Baixa o snapshot JSON completo (cópia extra para pendrive/nuvem, se quiserem). */
    @GetMapping("/snapshot")
    public ResponseEntity<SnapshotBackup> snapshot() {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename("kavika-backup-" + LocalDate.now() + ".json", StandardCharsets.UTF_8).build()
                        .toString())
                .contentType(MediaType.APPLICATION_JSON)
                .body(backup.snapshotAtual());
    }

    /** Restaura um snapshot; só funciona com o banco vazio. */
    @PostMapping("/restaurar")
    public ResultadoRestauracao restaurar(@RequestParam("arquivo") MultipartFile arquivo) throws IOException {
        if (arquivo.isEmpty()) {
            throw new NegocioException("Selecione o arquivo de backup (.json).");
        }
        try {
            return backup.restaurar(backup.ler(arquivo.getBytes()));
        } catch (com.fasterxml.jackson.core.JsonProcessingException ex) {
            throw new NegocioException("O arquivo não é um backup válido do Kavika Estoque.");
        }
    }
}
