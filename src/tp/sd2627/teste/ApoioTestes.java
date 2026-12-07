package tp.sd2627.teste;

import java.util.List;

/**
 * Pequenas contas que mais do que um teste faz: ler um campo de um registo, calcular o
 * mínimo da próxima licitação e conferir os números de ordem. Estão aqui para cada teste
 * mostrar só o seu cenário.
 */
final class ApoioTestes {

    /** O valor numérico de um campo nome=valor de um registo (CONSULTAR, LISTAR). */
    static int campo(String registo, String nome) {
        for (String parte : registo.split(" ")) {
            if (parte.startsWith(nome + "=")) {
                return Integer.parseInt(parte.substring(nome.length() + 1));
            }
        }

        throw new IllegalStateException("registo sem " + nome + ": " + registo);
    }

    /** O mínimo da próxima licitação: a base, se ainda não há licitações; senão melhor + 1. */
    static int minimo(String registo, int base) {
        if (campo(registo, "licitacoes") == 0) {
            return base;
        } else {
            return campo(registo, "melhor") + 1;
        }
    }

    /**
     * Confere que os n recebidos são exatamente 1..total, sem buracos nem repetidos.
     * Cada problema encontrado é acrescentado a {@code problemas}.
     */
    static void conferirNumeros(List<Integer> numeros, List<String> problemas) {
        int total = numeros.size();
        boolean[] visto = new boolean[total + 1];

        for (int n : numeros) {
            if (n < 1 || n > total || visto[n]) {
                problemas.add("n repetido ou fora de 1.." + total + ": " + n);
            } else {
                visto[n] = true;
            }
        }
    }

    /** "PASSA" ou "FALHA", para o início da linha de resultado. */
    static String veredicto(boolean passou) {
        if (passou) {
            return "PASSA";
        } else {
            return "FALHA";
        }
    }

    private ApoioTestes() {
    }
}
