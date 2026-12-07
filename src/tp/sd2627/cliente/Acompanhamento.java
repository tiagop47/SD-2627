package tp.sd2627.cliente;

import java.io.IOException;
import java.io.PrintStream;
import java.util.HashMap;
import java.util.Map;

import tp.sd2627.avisos.Aviso;
import tp.sd2627.cliente.PedidoEstado.EstadoLeilao;

/**
 * Os leilões que o utilizador acompanha e o último aviso visto em cada um.
 *
 * Regra para cada aviso recebido de um leilão acompanhado, com ultima = última seq vista:
 *
 *   seq <= ultima       já visto ou já coberto pelo estado pedido: ignora-se (sem repetir);
 *   seq == ultima + 1   é o seguinte: mostra-se e ultima = seq;
 *   seq >  ultima + 1   PERDA: perderam-se avisos pelo meio. Pede-se o estado por TCP
 *                       (ESTADO), mostra-se e continua-se a partir da seq que ele traz.
 *
 * Se o pedido de estado falhar (servidor em baixo ou mudo), o leilão fica "por recuperar":
 *   - a seq NÃO avança e os avisos que forem chegando não se mostram. Mostrá-los era
 *     esconder a lacuna: o seguinte já pareceria "o próximo" e nunca mais se recuperava;
 *   - volta-se a tentar, no máximo de 2 em 2 s, quando chega outro aviso (de qualquer
 *     leilão) ou quando a thread dos avisos acorda sem nada para ler
 *     (tentarRecuperacoesPendentes);
 *   - quando o estado chegar, cobre tudo o que ficou por mostrar.
 *
 * Assim o utilizador vê o estado atual e todos os avisos seguintes, cada um uma só vez.
 * Não se mostram as licitações perdidas, só o estado que elas deixaram (o enunciado não
 * o exige). Limitação: a perda do ÚLTIMO aviso só se nota quando chegar outro desse leilão.
 *
 * Duas threads usam esta classe: a do teclado (/seguir, /deixar) e a dos avisos. Os
 * métodos são synchronized para um aviso não ser tratado a meio de um /seguir. Enquanto
 * se espera pelo ESTADO (no máximo 4 s, pelos tempos-limite do PedidoEstado), os avisos
 * novos ficam no buffer do socket UDP e são tratados a seguir.
 */
public class Acompanhamento {

    private static final long ESPERA_ENTRE_TENTATIVAS_MS = 2_000;

    /** O que se sabe de um leilão acompanhado. */
    private static class Seguido {
        int ultimaSeq;             // último aviso mostrado, ou coberto por um estado recuperado
        boolean porRecuperar;      // houve um salto e ainda não se conseguiu um estado novo
        boolean falhaAvisada;      // já se disse ao utilizador que a recuperação está a falhar
        long proximaTentativa;     // não voltar a pedir o estado antes desta hora

        Seguido(int ultimaSeq) {
            this.ultimaSeq = ultimaSeq;
        }
    }

    private final Map<Integer, Seguido> seguidos = new HashMap<>();
    private final PedidoEstado pedidoEstado;
    private final PrintStream ecra;

    Acompanhamento(PedidoEstado pedidoEstado, PrintStream ecra) {
        this.pedidoEstado = pedidoEstado;
        this.ecra = ecra;
    }

    /** Começa a acompanhar: mostra o estado atual e guarda a seq a partir da qual continuar. */
    synchronized void seguir(int id) {
        try {
            EstadoLeilao estado = pedidoEstado.pedir(id);
            seguidos.put(id, new Seguido(estado.seq()));

            ecra.println("[leilao " + id + "] a acompanhar. Estado atual (seq=" + estado.seq() + "): "
                    + estado.registo());

        } catch (IOException e) {
            ecra.println("[leilao " + id + "] nao foi possivel acompanhar: " + e.getMessage());
        }
    }

    synchronized void deixar(int id) {
        if (seguidos.remove(id) != null) {
            ecra.println("[leilao " + id + "] deixou de ser acompanhado.");
        }
    }

    /** Chamado pela thread dos avisos para cada aviso que chega (e não foi descartado). */
    synchronized void receber(Aviso aviso) {
        Seguido seguido = seguidos.get(aviso.id());

        if (seguido == null) {
            return;                                   // leilão que não se acompanha
        }
        if (aviso.seq() <= seguido.ultimaSeq) {
            return;                                   // já visto ou coberto pelo estado
        }
        if (!seguido.porRecuperar && aviso.seq() == seguido.ultimaSeq + 1) {
            mostrar(seguido, aviso);
            return;
        }
        if (!seguido.porRecuperar) {
            ecra.println("[leilao " + aviso.id() + "] PERDA: esperava seq=" + (seguido.ultimaSeq + 1)
                    + " e chegou seq=" + aviso.seq() + ". A recuperar o estado por TCP...");
            seguido.porRecuperar = true;
            seguido.proximaTentativa = 0;             // primeira tentativa: já
        }
        recuperar(aviso.id(), seguido);
        // O estado é pedido depois de o aviso ter saído, por isso normalmente já o inclui.
        // Se não incluir e for o seguinte, mostra-se agora.
        if (!seguido.porRecuperar && aviso.seq() == seguido.ultimaSeq + 1) {
            mostrar(seguido, aviso);
        }
    }

    /**
     * Chamado pela thread dos avisos depois de cada aviso e quando passa 1 s sem chegar
     * nenhum: volta a tentar as recuperações que falharam. Sem isto, um leilão sem mais
     * avisos seus nunca recuperava, mesmo com avisos de outros leilões a chegar.
     */
    synchronized void tentarRecuperacoesPendentes() {
        for (Map.Entry<Integer, Seguido> entrada : seguidos.entrySet()) {

            if (entrada.getValue().porRecuperar) {
                recuperar(entrada.getKey(), entrada.getValue());
            }
        }
    }

    /** Pede o estado, se já passou a espera entre tentativas. Só avança a seq se o obtiver. */
    private void recuperar(int id, Seguido seguido) {
        long agora = System.currentTimeMillis();

        if (agora < seguido.proximaTentativa) {
            return;
        }

        try {
            EstadoLeilao estado = pedidoEstado.pedir(id);

            seguido.ultimaSeq = Math.max(seguido.ultimaSeq, estado.seq());
            seguido.porRecuperar = false;
            seguido.falhaAvisada = false;

            ecra.println("[leilao " + id + "] estado recuperado (seq=" + estado.seq() + "): " + estado.registo());
        } catch (IOException e) {
            seguido.proximaTentativa = agora + ESPERA_ENTRE_TENTATIVAS_MS;
            if (!seguido.falhaAvisada) {              // uma mensagem por falha, não uma por tentativa
                ecra.println("[leilao " + id + "] recuperacao falhou (" + e.getMessage()
                        + "). Os avisos ficam por mostrar e volta-se a tentar de 2 em 2 s.");
                seguido.falhaAvisada = true;
            }
        }
    }

    private void mostrar(Seguido seguido, Aviso aviso) {
        seguido.ultimaSeq = aviso.seq();
        ecra.println("[leilao " + aviso.id() + "] " + aviso.linha());

        if (aviso.terminaLeilao()) {
            ecra.println("[leilao " + aviso.id() + "] terminou.");
        }
    }
}
