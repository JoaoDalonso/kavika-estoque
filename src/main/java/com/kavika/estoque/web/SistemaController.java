package com.kavika.estoque.web;

import com.kavika.estoque.config.KavikaProperties;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.Map;

@RestController
@RequestMapping("/api/sistema")
public class SistemaController {

    private final KavikaProperties props;

    public SistemaController(KavikaProperties props) {
        this.props = props;
    }

    @GetMapping("/info")
    public Map<String, Object> info() {
        return Map.of(
                "nome", "Kavika Estoque",
                "permitirSaldoNegativo", props.permitirSaldoNegativo(),
                "pastaDados", props.dataDir(),
                "agora", LocalDateTime.now().toString());
    }
}
