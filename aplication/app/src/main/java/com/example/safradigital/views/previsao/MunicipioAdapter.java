package com.example.safradigital.views.previsao;

import android.content.Context;
import android.widget.ArrayAdapter;
import android.widget.Filter;

import androidx.annotation.NonNull;

import com.example.safradigital.R;
import com.example.safradigital.predicao.TextoUtil;

import java.util.ArrayList;
import java.util.List;

/** Lista de municípios com busca que ignora acentos ("sao seb" encontra "São Sebastião do Paraíso"). */
class MunicipioAdapter extends ArrayAdapter<String> {

    private final List<String> todos;
    private final List<String> normalizados = new ArrayList<>();

    MunicipioAdapter(@NonNull Context context, @NonNull List<String> municipios) {
        super(context, R.layout.dropdown_item, R.id.textView, new ArrayList<>(municipios));
        todos = new ArrayList<>(municipios);
        for (String m : todos) normalizados.add(TextoUtil.normalizar(m));
    }

    @NonNull
    @Override
    public Filter getFilter() {
        return filtro;
    }

    private final Filter filtro = new Filter() {
        @Override
        protected FilterResults performFiltering(CharSequence busca) {
            List<String> inicio = new ArrayList<>(), contem = new ArrayList<>();
            String q = TextoUtil.normalizar(busca == null ? "" : busca.toString());
            for (int i = 0; i < todos.size(); i++) {
                String n = normalizados.get(i);
                if (q.isEmpty() || n.startsWith(q)) inicio.add(todos.get(i));
                else if (n.contains(q)) contem.add(todos.get(i));
            }
            inicio.addAll(contem);
            FilterResults r = new FilterResults();
            r.values = inicio;
            r.count = inicio.size();
            return r;
        }

        @Override
        @SuppressWarnings("unchecked")
        protected void publishResults(CharSequence busca, FilterResults resultados) {
            clear();
            if (resultados.values != null) addAll((List<String>) resultados.values);
            notifyDataSetChanged();
        }

        @Override
        public CharSequence convertResultToString(Object resultValue) {
            return (String) resultValue;
        }
    };
}
