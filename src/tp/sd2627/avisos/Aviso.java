package tp.sd2627.avisos;

/**
 * O formato dos avisos multicast (extensão nossa ao protocolo, descrita no relatório).
 *
 * Um aviso é um datagrama com uma linha de texto UTF-8, sem '\n'. Primeiro o tipo,
 * depois campos nome=valor separados por um espaço, como no registo do Anexo A:
 *
 *   LICITACAO id=<id> seq=<seq> valor=<valor> utilizador=<nome> restante=<s> prolongado=<0|1>
 *   FECHO     id=<id> seq=<seq> vencedor=<nome ou -> valor=<melhor>
 *   CANCELADO id=<id> seq=<seq>
 *
 * - Um só grupo para todos os leilões: o id diz a que leilão o aviso pertence.
 * - seq: número de sequência no leilão (1, 2, 3...), um por licitação, fecho ou cancelamento.
 *   Numa licitação é igual ao n devolvido no OK n=.
 * - prolongado=1: o anti-sniping adiou o fecho; restante já conta até à hora nova.
 *   Vai no aviso da própria licitação, sem gastar outro número de sequência.
 * - Nenhum campo tem espaços (nomes de utilizador não podem ter), por isso não há escapes.
 *   O maior aviso tem menos de 150 bytes; o recetor usa um buffer de 1024.
 */
public record Aviso(String tipo, int id, int seq, String linha) {

    public static final String LICITACAO = "LICITACAO";
    public static final String FECHO = "FECHO";
    public static final String CANCELADO = "CANCELADO";


    static String licitacao(int id, int seq, int valor, String licitador, int restante, boolean prolongado) {
        int marcaProlongado;
        if (prolongado) {
            marcaProlongado = 1;
        } else {
            marcaProlongado = 0;
        }

        return LICITACAO + " id=" + id + " seq=" + seq + " valor=" + valor + " utilizador=" + licitador
                + " restante=" + restante + " prolongado=" + marcaProlongado;
    }

    static String fecho(int id, int seq, String vencedor, int valor) {
        return FECHO + " id=" + id + " seq=" + seq + " vencedor=" + vencedor + " valor=" + valor;
    }

    static String cancelado(int id, int seq) {
        return CANCELADO + " id=" + id + " seq=" + seq;
    }


    /**
     * Lê um aviso recebido. Só interpreta o tipo, o id e a seq, que é o que o cliente
     * precisa para detetar perdas; o resto da linha é para mostrar.
     * Lança IllegalArgumentException se a linha não tiver a forma acima.
     */
    public static Aviso ler(String linha) {
        String[] campos = linha.split(" ");

        // Uma linha vazia ou só com espaços dá um array vazio (o split tira os campos
        // vazios do fim): sem esta verificação, campos[0] lançava uma exceção que
        // ninguém apanha e a thread de receção de avisos terminava.
        if (campos.length == 0) {
            throw new IllegalArgumentException("aviso vazio");
        }
        String tipo = campos[0];

        if (!tipo.equals(LICITACAO) && !tipo.equals(FECHO) && !tipo.equals(CANCELADO)) {
            throw new IllegalArgumentException("tipo de aviso desconhecido: " + tipo);
        }

        return new Aviso(tipo, numero(campos, "id"), numero(campos, "seq"), linha);
    }

    /** O fecho e o cancelamento são o último aviso de um leilão. */
    public boolean terminaLeilao() {
        return !tipo.equals(LICITACAO);
    }

    private static int numero(String[] campos, String nome) {
        String prefixo = nome + "=";

        for (String campo : campos) {
            if (campo.startsWith(prefixo)) {
                return Integer.parseInt(campo.substring(prefixo.length()));
            }
        }

        throw new IllegalArgumentException("aviso sem o campo " + nome);
    }
}
