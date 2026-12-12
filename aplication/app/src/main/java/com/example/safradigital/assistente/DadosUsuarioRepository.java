package com.example.safradigital.assistente;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.QuerySnapshot;

import java.util.function.Consumer;

/** Busca no Firestore as lavouras, talhões, funcionários e colheitas do usuário logado. */
public final class DadosUsuarioRepository {

    private DadosUsuarioRepository() {
    }

    public static void carregar(Consumer<DadosSafraUsuario> aoCarregar, Consumer<Exception> aoFalhar) {
        String uid = FirebaseAuth.getInstance().getUid();
        if (uid == null) {
            aoCarregar.accept(new DadosSafraUsuario());
            return;
        }
        FirebaseFirestore db = FirebaseFirestore.getInstance();
        Task<QuerySnapshot> lavouras = db.collection("lavouras").whereEqualTo("userId", uid).get();
        Task<QuerySnapshot> talhoes = db.collection("talhoes").whereEqualTo("userId", uid).get();
        Task<QuerySnapshot> funcionarios = db.collection("funcionarios").whereEqualTo("userId", uid).get();
        Task<QuerySnapshot> colheitas = db.collection("colheitas").whereEqualTo("userId", uid).get();

        Tasks.whenAllSuccess(lavouras, talhoes, funcionarios, colheitas)
                .addOnSuccessListener(r -> {
                    DadosSafraUsuario d = new DadosSafraUsuario();
                    for (DocumentSnapshot doc : lavouras.getResult()) {
                        d.lavouras.add(new DadosSafraUsuario.Lavoura(doc.getId(), texto(doc, "nomeLavoura")));
                    }
                    for (DocumentSnapshot doc : talhoes.getResult()) {
                        d.talhoes.add(new DadosSafraUsuario.Talhao(doc.getId(), doc.getString("idLavoura"),
                                texto(doc, "nomeTalhao"), numero(doc, "precoTalhao")));
                    }
                    for (DocumentSnapshot doc : funcionarios.getResult()) {
                        d.funcionarios.add(new DadosSafraUsuario.Funcionario(doc.getId(), texto(doc, "nomeFuncionario")));
                    }
                    for (DocumentSnapshot doc : colheitas.getResult()) {
                        d.colheitas.add(new DadosSafraUsuario.Colheita(doc.getString("idLavoura"),
                                doc.getString("idTalhao"), doc.getString("idFuncionario"), numero(doc, "quantidade")));
                    }
                    aoCarregar.accept(d);
                })
                .addOnFailureListener(aoFalhar::accept);
    }

    private static String texto(DocumentSnapshot doc, String campo) {
        String s = doc.getString(campo);
        return s != null ? s : "";
    }

    private static double numero(DocumentSnapshot doc, String campo) {
        Object v = doc.get(campo);
        return v instanceof Number ? ((Number) v).doubleValue() : 0;
    }
}
