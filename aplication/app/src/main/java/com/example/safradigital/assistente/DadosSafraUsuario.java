package com.example.safradigital.assistente;

import java.util.ArrayList;
import java.util.List;

/** Dados do próprio usuário (Firestore) usados no contexto do assistente. */
public class DadosSafraUsuario {

    public static class Lavoura {
        public final String id, nome;

        public Lavoura(String id, String nome) {
            this.id = id;
            this.nome = nome;
        }
    }

    public static class Talhao {
        public final String id, idLavoura, nome;
        public final double valorPorSaca;

        public Talhao(String id, String idLavoura, String nome, double valorPorSaca) {
            this.id = id;
            this.idLavoura = idLavoura;
            this.nome = nome;
            this.valorPorSaca = valorPorSaca;
        }
    }

    public static class Funcionario {
        public final String id, nome;

        public Funcionario(String id, String nome) {
            this.id = id;
            this.nome = nome;
        }
    }

    public static class Colheita {
        public final String idLavoura, idTalhao, idFuncionario;
        public final double sacas;

        public Colheita(String idLavoura, String idTalhao, String idFuncionario, double sacas) {
            this.idLavoura = idLavoura;
            this.idTalhao = idTalhao;
            this.idFuncionario = idFuncionario;
            this.sacas = sacas;
        }
    }

    public final List<Lavoura> lavouras = new ArrayList<>();
    public final List<Talhao> talhoes = new ArrayList<>();
    public final List<Funcionario> funcionarios = new ArrayList<>();
    public final List<Colheita> colheitas = new ArrayList<>();
}
