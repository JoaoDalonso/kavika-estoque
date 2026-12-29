package com.kavika.estoque.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record EstornoRequest(@NotBlank @Size(max = 300) String motivo) {
}
