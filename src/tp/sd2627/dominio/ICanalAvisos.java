package tp.sd2627.dominio;

/**
 * O Estado chama este canal sob o mesmo bloqueio que protege o leilão, depois
 * de gravar a alteração e atualizar a memória. O canal trata as falhas de envio
 * para que uma alteração gravada possa receber a confirmação.
 * A sequência é própria de cada leilão e avança a cada licitação aceite e no
 * fecho ou cancelamento.
 */
public interface ICanalAvisos {

    /**
     * Licitação aceite. {@code prolongado} diz se o anti-sniping adiou o fecho:
     * nesse caso {@code restante} já é o tempo até à hora nova.
     */
    void licitacao(int id, int seq, int valor, String licitador, int restante, boolean prolongado);

    /** Fecho pela hora. {@code vencedor} é "-" se não houve licitações. */
    void fecho(int id, int seq, String vencedor, int valor);

    /** Cancelamento pela consola de administração: fecha sem vencedor. */
    void cancelamento(int id, int seq);

    /** Um canal que não envia nada (para testes que só medem o Estado). */
    ICanalAvisos NENHUM = new ICanalAvisos() {
        @Override
        public void licitacao(int id, int seq, int valor, String licitador, int restante, boolean prolongado) {
        }

        @Override
        public void fecho(int id, int seq, String vencedor, int valor) {
        }

        @Override
        public void cancelamento(int id, int seq) {
        }
    };
}
