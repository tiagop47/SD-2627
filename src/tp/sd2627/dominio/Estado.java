package tp.sd2627.dominio;

import java.io.IOException;
import java.util.*;

import tp.sd2627.persistencia.Historico;
import tp.sd2627.protocolo.ErroPedido;

/**
 * As ligações TCP, a consola RMI e a tarefa de fecho usam o mesmo bloqueio.
 * Ao licitar, fechar ou cancelar, a validação, a escrita no histórico e a
 * atualização em memória ficam juntas. Assim, quem entrar a seguir já vê
 * o resultado da operação anterior. Os avisos são enviados após a atualização.
 */
public final class Estado {

    private final Map<String, Utilizador> utilizadores = new HashMap<>();

    /** Quantas ligações cada utilizador tem com sessão iniciada (para a consola RMI). */
    private final Map<String, Integer> sessoes = new HashMap<>();

    /** Leilões por id. O TreeMap mantém os ids ordenados: o LISTAR sai por id crescente. */
    private final AbstractMap<Integer, Leilao> leiloes = new TreeMap<>();

    private int proximoId = 1;

    private final Historico historico;
    private final ICanalAvisos avisos;

    /** Janela do anti-sniping, em milissegundos. 0 desliga. */
    private final long janelaAntiSnipingMs;

    /** Cria o estado e repõe tudo o que estiver no histórico. */
    public Estado(Historico historico, ICanalAvisos avisos, int antiSnipingSegundos) throws IOException {
        this.historico = historico;
        this.avisos = avisos;
        this.janelaAntiSnipingMs = antiSnipingSegundos * 1000L;

        repor();
    }

    /** REGISTAR: cria o utilizador se ainda não existir. Recebe só o resumo, nunca a palavra-passe. */
    public synchronized void registar(String nome, String resumoPalavraPasse) throws ErroPedido, IOException {
        if (utilizadores.containsKey(nome)) {
            throw new ErroPedido("EXISTE", "utilizador ja existe");
        }

        historico.registo(nome, resumoPalavraPasse);
        utilizadores.put(nome, new Utilizador(nome, resumoPalavraPasse));
    }

    /**
     * LOGIN: confere o resumo da palavra-passe e conta mais uma sessão deste utilizador.
     * O mesmo utilizador pode ter sessão em várias ligações ao mesmo tempo, por isso
     * guarda-se quantas tem, e não só "ligado ou não".
     */
    public synchronized void entrar(String nome, String resumoPalavraPasse) throws ErroPedido {
        Utilizador utilizador = utilizadores.get(nome);

        if (utilizador == null || !utilizador.confere(resumoPalavraPasse)) {
            // Mesma resposta para utilizador inexistente e palavra-passe errada (A.3).
            throw new ErroPedido("CREDENCIAIS", "utilizador ou palavra-passe errados");
        }

        // Conta mais uma sessão deste utilizador (o mesmo nome pode estar em várias ligações).
        Integer contagem = sessoes.get(nome);
        if (contagem == null) {
            sessoes.put(nome, 1);
        } else {
            sessoes.put(nome, contagem + 1);
        }
    }

    /** Fim da sessão de uma ligação (SAIR ou ligação perdida). */
    public synchronized void sair(String nome) {
        Integer contagem = sessoes.get(nome);
        if (contagem == null) {
            return;
        }
        if (contagem <= 1) {
            sessoes.remove(nome);
        } else {
            sessoes.put(nome, contagem - 1);
        }
    }

    /** Utilizadores com pelo menos uma sessão iniciada, por ordem alfabética (para a consola RMI). */
    public synchronized List<String> sessoesAbertas() {
        List<String> nomes = new ArrayList<>(sessoes.keySet());
        Collections.sort(nomes);
        return nomes;
    }


    /**
     * CRIAR: cria o leilão e devolve o id. A hora de fecho vem do relógio do servidor:
     * o cliente manda só a duração.
     */
    public synchronized int criar(String criador, int base, int incremento, int duracaoSegundos, String artigo) throws IOException {
        int id = proximoId;
        long horaFecho = System.currentTimeMillis() + duracaoSegundos * 1000L;

        historico.leilao(id, criador, base, incremento, horaFecho, artigo);

        leiloes.put(id, new Leilao(id, criador, base, incremento, horaFecho, artigo));
        proximoId++;
        return id;
    }

    /** LISTAR: uma linha "LEILAO <registo>" por leilão, por id crescente. */
    public synchronized List<String> listar() {
        long agora = System.currentTimeMillis();
        List<String> linhas = new ArrayList<>();

        for (Leilao leilao : leiloes.values()) {
            linhas.add("LEILAO " + leilao.registo(agora));
        }

        return linhas;
    }

    /** CONSULTAR: o registo do leilão. */
    public synchronized String consultar(int id) throws ErroPedido {
        return existente(id).registo(System.currentTimeMillis());
    }

    /**
     * ESTADO (extensão nossa): "seq=<s> " seguido do registo, lidos de uma só vez.
     * Como estão no mesmo synchronized, a seq é exatamente a do último aviso já incluído
     * no registo. O cliente continua a partir dela: avisos com seq menor ou igual já estão
     * cobertos por este estado.
     */
    public synchronized String estadoComSequencia(int id) throws ErroPedido {
        Leilao leilao = existente(id);
        return "seq=" + leilao.sequencia() + " " + leilao.registo(System.currentTimeMillis());
    }

    /**
     * LICITAR: a operação mais importante do servidor. Devolve o número de ordem (n).
     *
     * Tudo acontece dentro deste synchronized: N licitações concorrentes são tratadas uma
     * a seguir à outra, e cada uma é avaliada contra o estado que a anterior deixou.
     * Erros pela ordem do Anexo A: INEXISTENTE, FECHADO, PROPRIO, BAIXA.
     */
    public synchronized int licitar(String licitador, int id, int valor) throws ErroPedido, IOException {
        Leilao leilao = existente(id);
        long agora = System.currentTimeMillis();

        if (!leilao.estaAberto(agora)) {
            throw new ErroPedido("FECHADO", "leilao fechado");
        }

        if (leilao.getCriador().equals(licitador)) {
            throw new ErroPedido("PROPRIO", "o criador nao pode licitar no proprio leilao");
        }

        if (valor < leilao.minimo()) {
            throw new ErroPedido("BAIXA", "valor inferior ao minimo " + leilao.minimo());
        }

        int n = leilao.getLicitacoes() + 1;
        long horaFecho = horaFechoDepoisDeLicitar(leilao.getHoraFecho(), agora);
        boolean prolongado = horaFecho != leilao.getHoraFecho();

        historico.licitacao(id, n, valor, licitador, horaFecho);

        leilao.aceitar(valor, licitador, horaFecho);

        avisos.licitacao(id, leilao.sequencia(), valor, licitador, leilao.restante(agora), prolongado);
        return n;
    }

    /**
     * Anti-sniping: uma licitação aceite nos últimos N segundos adia o fecho para
     * agora + N, pelo relógio do servidor. Fora dessa janela a hora fica igual.
     *
     * Nunca antecipa: só se chega a "agora + N" quando faltam menos de N segundos, e nesse
     * caso agora + N é mais tarde do que a hora atual. A hora nova vai na linha LIC do
     * histórico, no aviso (prolongado=1) e no restante do CONSULTAR; o fecho automático
     * lê-a sempre de novo, por isso nunca fecha à hora antiga.
     */
    private long horaFechoDepoisDeLicitar(long horaFechoAtual, long agora) {
        boolean dentroDaJanela = horaFechoAtual - agora < janelaAntiSnipingMs;

        if (dentroDaJanela) {
            return agora + janelaAntiSnipingMs;
        } else {
            return horaFechoAtual;
        }
    }

    /**
     * Cancelamento pela consola de administração: fecha um leilão aberto, sem vencedor.
     *
     * Usa o mesmo lock que licitar, por isso uma licitação e um cancelamento simultâneos
     * ficam por uma ordem: quem entrar primeiro no synchronized ganha.
     *   - licitação primeiro: recebe OK, fica gravada e conta; depois o leilão é cancelado.
     *   - cancelamento primeiro: a licitação encontra o leilão fechado e recebe FECHADO.
     * Quando a consola recebe a confirmação, o CAN já está gravado: nenhuma licitação
     * posterior é aceite, e nenhuma que já recebeu OK se perde.
     */
    public synchronized void cancelar(int id) throws ErroPedido, IOException {
        Leilao leilao = existente(id);

        if (!leilao.estaAberto(System.currentTimeMillis())) {
            throw new ErroPedido("FECHADO", "so se pode cancelar um leilao aberto");
        }

        historico.cancelamento(id);
        leilao.cancelar();

        avisos.cancelamento(id, leilao.sequencia());
        System.out.println("Leilao " + id + " cancelado pela administracao.");
    }

    /**
     * Fecha os leilões cuja hora já passou: grava o fecho, marca-o e anuncia o vencedor.
     * É chamado de 250 em 250 ms pela tarefa de fecho automático e logo no arranque, o
     * que fecha também os leilões que venceram com o servidor parado.
     *
     * Usa o mesmo lock que licitar: nenhuma licitação se intercala com um fecho. E lê a
     * hora de fecho de AGORA, por isso respeita sempre um prazo adiado pelo anti-sniping.
     */
    public synchronized void fecharVencidos() throws IOException {
        long agora = System.currentTimeMillis();

        for (Leilao leilao : leiloes.values()) {
            if (leilao.precisaDeFechar(agora)) {

                historico.fecho(leilao.getId());
                leilao.fechar();

                avisos.fecho(leilao.getId(), leilao.sequencia(), leilao.getVencedorOuTraco(), leilao.getMelhor());

                System.out.println("Leilao " + leilao.getId() + " fechou; vencedor: "
                        + leilao.getVencedorOuTraco());
            }
        }
    }

    private Leilao existente(int id) throws ErroPedido {
        Leilao leilao = leiloes.get(id);

        if (leilao == null) {
            throw new ErroPedido("INEXISTENTE", "leilao inexistente");
        }

        return leilao;
    }


    /**
     * Relê o histórico e aplica cada linha, pela ordem em que foi gravada.
     *
     * A última linha cortada a meio (o servidor caiu a gravar) já foi retirada pelo
     * FicheiroTexto: essa nunca recebeu OK. Uma linha COMPLETA inválida (campos errados,
     * número inválido, leilão que não existe, licitação fora de ordem) é outra coisa: o
     * ficheiro foi estragado. Ignorá-la e continuar arrancava com um estado diferente do
     * que os clientes viram confirmado, sem ninguém dar por isso. Por isso o servidor
     * recusa arrancar e diz qual é a linha. As sessões não se repõem: pertencem a
     * ligações vivas.
     */
    private void repor() throws IOException {
        List<String> linhas = historico.lerLinhas();

        for (int i = 0; i < linhas.size(); i++) {
            try {
                reporLinha(linhas.get(i));
            } catch (IllegalArgumentException e) {
                throw new IOException("historico estragado na linha " + (i + 1) + " (" + e.getMessage() + ")");
            }
        }

        System.out.println("Historico: " + utilizadores.size() + " utilizador(es) e "
                + leiloes.size() + " leilao(oes) repostos.");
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

        if (!Utilizador.validarHash(campos[2])) {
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
