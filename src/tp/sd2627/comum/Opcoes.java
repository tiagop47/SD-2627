package tp.sd2627.comum;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * As opções da linha de comandos, no formato {@code --nome=valor}.
 *
 * Usada pelos três programas (servidor, cliente e consola de administração), para que
 * todos aceitem as opções da mesma maneira e expliquem o erro em vez de rebentarem
 * com um NumberFormatException. Exemplo:
 *
 *   java -cp out tp.sd2627.servidor.Servidor --porto=5050 --porto-udp=6061
 *
 * Uma opção que o programa não conhece é um erro (apanha gralhas como --prto=5050).
 */
public final class Opcoes {

    private final Map<String, String> valores = new HashMap<>();
    private final Set<String> conhecidas = new HashSet<>();

    private Opcoes() {
    }

    /** Lê os argumentos. Lança IllegalArgumentException se algum não for {@code --nome=valor}. */
    public static Opcoes ler(String[] args) {
        Opcoes opcoes = new Opcoes();

        for (String argumento : args) {
            int igual = argumento.indexOf('=');

            if (!argumento.startsWith("--") || igual < 3) {
                throw new IllegalArgumentException("argumento invalido: " + argumento
                        + " (use --nome=valor)");
            }

            opcoes.valores.put(argumento.substring(2, igual), argumento.substring(igual + 1));
        }

        return opcoes;
    }

    /** O texto da opção, ou o valor por omissão se não foi indicada. */
    public String texto(String nome, String porOmissao) {
        conhecidas.add(nome);

        return valores.getOrDefault(nome, porOmissao);
    }

    /** O número da opção, entre minimo e maximo, ou o valor por omissão se não foi indicada. */
    public int inteiro(String nome, int porOmissao, int minimo, int maximo) {
        conhecidas.add(nome);
        String texto = valores.get(nome);

        if (texto == null) {
            return porOmissao;
        }

        try {
            int valor = Integer.parseInt(texto);
            if (valor >= minimo && valor <= maximo) {

                return valor;
            }
        } catch (NumberFormatException e) {
            // cai na mensagem de erro abaixo
        }

        throw new IllegalArgumentException("--" + nome + " tem de ser um numero entre "
                + minimo + " e " + maximo + " (veio \"" + texto + "\")");
    }

    /** Um porto TCP/UDP válido: a partir de 1024 e nunca 5000 (regras do enunciado). */
    public int porto(String nome, int porOmissao) {
        int porto = inteiro(nome, porOmissao, 1024, 65535);

        if (porto == 5000) {
            throw new IllegalArgumentException("--" + nome + " nao pode ser 5000 (ocupado pelo AirPlay no macOS)");
        }

        return porto;
    }

    /** Chamar depois de ler todas as opções: recusa as que o programa não conhece. */
    public void recusarDesconhecidas() {
        for (String nome : valores.keySet()) {
            if (!conhecidas.contains(nome)) {
                throw new IllegalArgumentException("opção desconhecida: --" + nome);
            }
        }
    }
}
