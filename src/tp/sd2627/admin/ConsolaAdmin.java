package tp.sd2627.admin;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.PrintStream;
import java.rmi.NotBoundException;
import java.rmi.RemoteException;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.util.List;

import tp.sd2627.comum.Consola;
import tp.sd2627.comum.Opcoes;
import tp.sd2627.protocolo.ErroPedido;

/**
 * O processo da consola de administração: fala com o servidor por Java RMI.
 *
 * Não guarda estado nenhum: cada comando é uma chamada remota e o que se mostra vem
 * sempre do servidor.
 *
 * Comandos:
 *   leiloes          lista os leilões
 *   sessoes          lista os utilizadores com sessão iniciada
 *   cancelar <id>    cancela um leilão aberto
 *   sair
 *
 * Opções: --host=localhost  --porto-rmi=5051 (o porto do registo RMI do servidor)
 *
 * Compilar (README, secção 1):
 *   javac --release 17 -encoding UTF-8 -d out (Get-ChildItem src -Recurse -Filter *.java).FullName
 * Correr (com o servidor ligado):
 *   java -cp out tp.sd2627.admin.ConsolaAdmin [opções]
 */
public final class ConsolaAdmin {

    private static final PrintStream ECRA = Consola.ECRA;

    public static void main(String[] args) {
        try {
            Opcoes opcoes = Opcoes.ler(args);

            String host = opcoes.texto("host", "localhost");
            int portoRmi = opcoes.porto("porto-rmi", 5051);

            opcoes.recusarDesconhecidas();

            Registry registo = LocateRegistry.getRegistry(host, portoRmi);
            IAdminServico servico = (IAdminServico) registo.lookup(IAdminServico.NOME);

            ECRA.println("Ligado a administracao em " + host + ":" + portoRmi
                    + ". Comandos: leiloes, sessoes, cancelar <id>, sair.");

            conversar(servico);

        } catch (IllegalArgumentException e) {
            System.err.println("Erro: " + e.getMessage());
            System.exit(2);

        } catch (RemoteException | NotBoundException e) {
            System.err.println("Servidor de administracao inacessivel: " + Consola.mensagemCurta(e));
            System.exit(1);

        } catch (IOException e) {
            System.err.println("Erro a ler o teclado: " + e.getMessage());
            System.exit(1);
        }
    }

    private static void conversar(IAdminServico servico) throws IOException {
        BufferedReader teclado = Consola.teclado();
        String linha;

        while ((linha = Consola.lerLinha(teclado)) != null && !linha.equals("sair")) {
            try {
                executar(linha.trim().split(" "), servico);
            } catch (RemoteException e) {
                // A chamada pode ou não ter chegado ao servidor: no caso de um cancelamento,
                // ver com "leiloes" se ficou feito antes de o repetir.
                ECRA.println("Falha na chamada remota (o servidor caiu?): " + Consola.mensagemCurta(e));
            } catch (ErroPedido e) {
                ECRA.println(e.resposta());
            }
        }
    }

    private static void executar(String[] partes, IAdminServico servico) throws RemoteException, ErroPedido {
        switch (partes[0]) {
            case "leiloes":
                mostrar(servico.listarLeiloes(), "Nenhum leilao.");
                break;
            case "sessoes":
                mostrar(servico.listarSessoes(), "Ninguem com sessao iniciada.");
                break;
            case "cancelar":
                cancelar(partes, servico);
                break;
            default:
                ECRA.println("Comandos: leiloes, sessoes, cancelar <id>, sair");
        }
    }

    private static void cancelar(String[] partes, IAdminServico servico) throws RemoteException, ErroPedido {
        int id;
        try {
            id = Integer.parseInt(partes[1]);
        } catch (ArrayIndexOutOfBoundsException | NumberFormatException e) {
            ECRA.println("Uso: cancelar <id>");

            return;
        }
        servico.cancelar(id);   // um id negativo ou que não existe dá ERRO INEXISTENTE do servidor
        ECRA.println("OK: leilao " + id + " cancelado.");
    }

    private static void mostrar(List<String> linhas, String seVazio) {
        if (linhas.isEmpty()) {
            ECRA.println(seVazio);
        }
        for (String linha : linhas) {
            ECRA.println(linha);
        }
    }

    private ConsolaAdmin() {
    }
}
