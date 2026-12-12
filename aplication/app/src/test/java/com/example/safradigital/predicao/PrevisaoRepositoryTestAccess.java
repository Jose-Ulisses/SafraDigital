package com.example.safradigital.predicao;

import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/** Acesso de teste ao arquivo de previsão do App (assets). */
public final class PrevisaoRepositoryTestAccess {
    private PrevisaoRepositoryTestAccess() {
    }

    public static PrevisaoRepository.Dados carregarAsset() throws Exception {
        String json = new String(Files.readAllBytes(Paths.get("src/main/assets/previsao_safra.json")),
                StandardCharsets.UTF_8);
        return PrevisaoRepository.parse(new JSONObject(json));
    }
}
