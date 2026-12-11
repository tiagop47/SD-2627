package tp.sd2627.dominio;

import java.io.IOException;
import java.util.List;
import java.util.Map;

import tp.sd2627.persistencia.Historico;

/**
 * Repõe os utilizadores e os leilões a partir das linhas do histórico, no arranque.
 *
 * Aplica cada linha pela ordem em que foi gravada. A última linha cortada a meio (o
 * servidor caiu a gravar) já foi retirada pelo FicheiroTexto: essa nunca recebeu OK.
 * Uma linha COMPLETA inválida (campos errados, número inválido, leilão que não existe,
 * licitação fora de ordem) é outra coisa: o ficheiro foi estragado. Ignorá-la e continuar
 * arrancava com um estado diferente do que os clientes viram confirmado, sem ninguém dar
 * por isso. Por isso o servidor recusa arrancar e diz qual é a linha. As sessões não se
 * repõem: pertencem a ligações vivas.
 *
 * Só o construtor do Estado usa esta classe, uma vez, antes de haver outras threads:
 * por isso não precisa de lock. Fica fora do Estado porque só corre no arranque, e o
 * Estado fica só com as operações que correm com o servidor ligado.
 */
final class Reposicao {

    private final Map<String, Utilizador> utilizadores;
    private final Map<Integer, Leilao> leiloes;
    private int proximoId = 1;

    /** Recebe os mapas do Estado, que esta classe preenche. */
    Reposicao(Map<String, Utilizador> utilizadores, Map<Integer, Leilao> leiloes) {
        this.utilizadores = utilizadores;
        this.leiloes = leiloes;
    }

    /** Aplica as linhas e devolve o próximo id livre. Lança IOException se uma estiver estragada. */
    int aplicar(List<String> linhas) throws IOException {
        for (int i = 0; i < linhas.size(); i++) {
            try {
                reporLinha(linhas.get(i));
            } catch (IllegalArgumentException e) {
                throw new IOException("historico estragado na linha " + (i + 1) + " (" + e.getMessage() + ")");
            }
        }

        System.out.println("Historico: " + utilizadores.size() + " utilizador(es) e "
                + leiloes.size() + " leilao(oes) repostos.");

        return proximoId;
    }

    private void reporLinha(String linha) {
        String[] campos = linha.split(" ", -1);

        switch (campos[0]) {
            case Historico.REGISTO:
                reporRegisto(campos);
                break;
            case Historico.LEILAO:
                reporLeilao(linha.split(" ", 7));
                break;
            case Historico.LICITACAO:
                reporLicitacao(campos);
                break;
            case Historico.FECHO:
                reporFim(campos, false);
                break;
            case Historico.CANCELAMENTO:
                reporFim(campos, true);
                break;

            default:
                throw new IllegalArgumentException("tipo desconhecido");
        }
    }

    /** REG <utilizador> <resumo> */
    private void reporRegisto(String[] campos) {
        exigirCampos(campos, 3);

        if (!Utilizador.resumoValido(campos[2])) {
            throw new IllegalArgumentException("resumo SHA-256 invalido");
        }

        utilizadores.put(campos[1], new Utilizador(campos[1], campos[2]));
    }

    /** LEI <id> <criador> <base> <incremento> <horaFecho> <artigo> */
    private void reporLeilao(String[] campos) {
        exigirCampos(campos, 7);
        int id = Integer.parseInt(campos[1]);
        Leilao leilao = new Leilao(id, campos[2], Integer.parseInt(campos[3]),
                Integer.parseInt(campos[4]), Long.parseLong(campos[5]), campos[6]);

        leiloes.put(id, leilao);
        proximoId = Math.max(proximoId, id + 1);
    }

    /** LIC <id> <n> <valor> <utilizador> <horaFecho> */
    private void reporLicitacao(String[] campos) {
        exigirCampos(campos, 6);
        Leilao leilao = leilaoDoHistorico(campos[1]);

        // O n gravado tem de ser o seguinte deste leilão. Se não for, falta ou sobra
        // uma licitação no ficheiro, e o número de licitações e a sequência dos avisos
        // depois do arranque já não batiam com os OK n=... dados aos clientes.
        int n = Integer.parseInt(campos[2]);
        if (n != leilao.getLicitacoes() + 1) {
            throw new IllegalArgumentException("licitacao n=" + n + " do leilao " + campos[1]
                    + ", esperava n=" + (leilao.getLicitacoes() + 1));
        }

        leilao.aceitar(Integer.parseInt(campos[3]), campos[4], Long.parseLong(campos[5]));
    }

    /** FEC <id>  ou  CAN <id> */
    private void reporFim(String[] campos, boolean cancelado) {
        exigirCampos(campos, 2);

        Leilao leilao = leilaoDoHistorico(campos[1]);

        if (cancelado) {
            leilao.cancelar();
        } else {
            leilao.fechar();
        }
    }

    private Leilao leilaoDoHistorico(String id) {
        Leilao leilao = leiloes.get(Integer.parseInt(id));
        if (leilao == null) {
            throw new IllegalArgumentException("leilao " + id + " nao existe");
        }

        return leilao;
    }

    private static void exigirCampos(String[] campos, int quantos) {
        if (campos.length != quantos) {
            throw new IllegalArgumentException("esperava " + quantos + " campos e tem " + campos.length);
        }
    }
}
