package tp.sd2627.dominio;

/**
 * Um leilão: os seus dados e as regras que se calculam a partir deles.
 *
 * Só o Estado cria e altera leilões, sempre dentro do seu synchronized; no arranque,
 * antes de haver outras threads, a Reposicao refá-los a partir do histórico. Por isso a
 * classe e os métodos que alteram não são public: fora do pacote ninguém lhes chega,
 * e o Estado só devolve texto (o registo), nunca o objeto.
 *
 * Tempo: a hora de fecho é absoluta, em milissegundos do relógio do servidor. Nunca se
 * guarda a duração, senão ao reiniciar o leilão renascia com o tempo todo outra vez.
 *
 * "Aberto" calcula-se com a hora de agora, não é uma flag: a tarefa de fecho automático
 * pode atrasar-se até 1 s, mas uma licitação a partir da hora de fecho é logo recusada.
 * A flag {@code terminado} diz outra coisa: que o fim (fecho ou cancelamento) já foi
 * gravado no histórico e anunciado.
 */
final class Leilao {

    private final int id;
    private final String criador;
    private final int base;
    private final int incremento;
    private final String artigo;

    private long horaFecho;        // só muda para mais tarde (anti-sniping)
    private int melhor;            // 0 enquanto não há licitações
    private String vencedor;       // null enquanto não há licitações
    private int licitacoes;        // licitações aceites
    private boolean terminado;     // o fecho ou o cancelamento já foram gravados e anunciados
    private boolean cancelado;     // terminou pela consola de administração

    Leilao(int id, String criador, int base, int incremento, long horaFecho, String artigo) {
        this.id = id;
        this.criador = criador;
        this.base = base;
        this.incremento = incremento;
        this.horaFecho = horaFecho;
        this.artigo = artigo;
    }


    /** Aberto: ainda não terminou e a hora do servidor é anterior à hora de fecho. */
    boolean estaAberto(long agora) {
        return !terminado && agora < horaFecho;
    }

    /** A hora de fecho já passou, mas o fecho ainda não foi gravado nem anunciado. */
    boolean precisaDeFechar(long agora) {
        return !terminado && agora >= horaFecho;
    }

    /** O valor mínimo da próxima licitação: a base, ou o melhor + incremento. */
    int minimo() {
        if (licitacoes == 0) {
            return base;
        } else {
            return melhor + incremento;
        }
    }

    /** Segundos até ao fecho, arredondados para cima; 0 se já não está aberto. */
    int restante(long agora) {
        if (!estaAberto(agora)) {
            return 0;
        }

        // (ms + 999) / 1000 arredonda para cima: 59,7 s dão 60, não 59.
        return (int) ((horaFecho - agora + 999) / 1000);
    }

    /**
     * Número de sequência do último aviso deste leilão: um por licitação aceite e mais um
     * pelo fecho ou cancelamento. Não é o número de licitações: o fim também conta.
     */
    int sequencia() {
        if (terminado) {
            return licitacoes + 1;
        } else {
            return licitacoes;
        }
    }

    /**
     * O registo do leilão numa linha, na ordem exata do Anexo A:
     * id estado melhor vencedor criador base incremento licitacoes restante artigo.
     * Um leilão cancelado aparece FECHADO e sem vencedor.
     */
    String registo(long agora) {
        String estado;
        if (estaAberto(agora)) {
            estado = "ABERTO";
        } else {
            estado = "FECHADO";
        }

        return "id=" + id
                + " estado=" + estado
                + " melhor=" + melhor
                + " vencedor=" + getVencedorOuTraco()
                + " criador=" + criador
                + " base=" + base
                + " incremento=" + incremento
                + " licitacoes=" + licitacoes
                + " restante=" + restante(agora)
                + " artigo=" + artigo;
    }


    /** Uma licitação já validada pelo Estado: passa a ser a melhor e a de maior n. */
    void aceitar(int valor, String licitador, long novaHoraFecho) {
        melhor = valor;
        vencedor = licitador;
        licitacoes++;
        horaFecho = novaHoraFecho;
    }

    /** O fecho pela hora já foi gravado (FEC). */
    void fechar() {
        terminado = true;
    }

    /** O cancelamento já foi gravado (CAN): fecha sem vencedor. */
    void cancelar() {
        terminado = true;
        cancelado = true;
    }


    int getId() {
        return id;
    }

    String getCriador() {
        return criador;
    }

    int getLicitacoes() {
        return licitacoes;
    }

    int getMelhor() {
        return melhor;
    }

    /** O vencedor, ou "-" se não houver (sem licitações ou cancelado). */
    String getVencedorOuTraco() {
        if (vencedor == null || cancelado) {
            return "-";
        } else {
            return vencedor;
        }
    }

    long getHoraFecho() {
        return horaFecho;
    }
}
