package tp.sd2627.persistencia;

import java.io.IOException;
import java.util.List;


/**
 * O histórico persistente: uma linha de texto por acontecimento, acrescentada ao fim.
 *
 * Formato (campos separados por um espaço; descrito também no relatório):
 *
 *   REG <utilizador> <resumoSHA256>                                registo de utilizador
 *   LEI <id> <criador> <base> <incremento> <horaFecho> <artigo>    leilão criado
 *   LIC <id> <n> <valor> <utilizador> <horaFecho>                  licitação aceite
 *   FEC <id>                                                       fecho pela hora
 *   CAN <id>                                                       cancelamento (consola RMI)
 *
 * - horaFecho: milissegundos do relógio do servidor (System.currentTimeMillis). Na LIC é a
 *   hora de fecho DEPOIS da licitação: muda quando o anti-sniping prolonga o leilão.
 * - O artigo é o último campo da LEI e é o único que pode ter espaços, como no CRIAR do
 *   Anexo A: lê-se com um split de limite 7 e não é preciso escapar nada.
 * - Só se grava o que aconteceu; o resto deduz-se. O vencedor, o melhor valor e o número
 *   de licitações vêm das linhas LIC; "fechado" vem de FEC ou CAN.
 *
 * Só o Estado chama estes métodos, e sempre de dentro dos seus métodos synchronized;
 * por isso esta classe não tem synchronized próprio, e a ordem das linhas no ficheiro
 * é a ordem real dos acontecimentos.
 * Cada método só regressa depois de a linha estar escrita (flush), e só depois disso o
 * Estado altera a memória e o servidor responde OK.
 */
public final class Historico {

    public static final String REGISTO = "REG";
    public static final String LEILAO = "LEI";
    public static final String LICITACAO = "LIC";
    public static final String FECHO = "FEC";
    public static final String CANCELAMENTO = "CAN";

    private final IGestorFicheiros ficheiros;

    public Historico(IGestorFicheiros ficheiros) {
        this.ficheiros = ficheiros;
    }

    public void registo(String utilizador, String resumoPalavraPasse) throws IOException {
        gravar(REGISTO + " " + utilizador + " " + resumoPalavraPasse);
    }

    public void leilao(int id, String criador, int base, int incremento, long horaFecho, String artigo)
            throws IOException {
        gravar(LEILAO + " " + id + " " + criador + " " + base + " " + incremento
                + " " + horaFecho + " " + artigo);
    }

    public void licitacao(int id, int n, int valor, String licitador, long horaFecho) throws IOException {
        gravar(LICITACAO + " " + id + " " + n + " " + valor + " " + licitador + " " + horaFecho);
    }

    public void fecho(int id) throws IOException {
        gravar(FECHO + " " + id);
    }

    public void cancelamento(int id) throws IOException {
        gravar(CANCELAMENTO + " " + id);
    }

    /** Todas as linhas completas, pela ordem em que foram gravadas (para o arranque). */
    public List<String> lerLinhas() throws IOException {
        return ficheiros.lerTudo();
    }

    /** Acrescenta uma linha ao ficheiro, já com o '\n' que a termina. */
    private void gravar(String linha) throws IOException {
        ficheiros.acrescentar(linha + "\n");
    }
}
