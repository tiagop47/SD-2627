package tp.sd2627.admin;

import java.rmi.NoSuchObjectException;
import java.rmi.RemoteException;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.rmi.server.UnicastRemoteObject;

import tp.sd2627.dominio.Estado;

/**
 * Publica o serviço de administração por RMI, dentro do processo do servidor.
 *
 *   1. cria o objeto remoto (AdminRemoto) sobre o mesmo Estado que as threads TCP usam;
 *   2. exporta-o: o RMI abre um porto livre (0 = escolhido pelo sistema) e dá o stub;
 *   3. cria o registo RMI neste processo, num porto diferente do TCP (por omissão 5051);
 *   4. regista o stub com o nome "admin".
 *
 * Guarda uma referência forte ao objeto remoto (o campo {@code objeto}): sem ela o
 * garbage collector podia recolhê-lo e a consola recebia NoSuchObjectException.
 */
public final class RegistoAdmin implements AutoCloseable {

    private final AdminRemoto objeto;
    private final Registry registo;

    public RegistoAdmin(int portoRmi, Estado estado) throws RemoteException {
        // O stub leva o endereço do servidor. Sem isto, pode levar um endereço de rede que
        // a consola não alcança (pista do enunciado). Um -D na linha de comandos ganha.
        if (System.getProperty("java.rmi.server.hostname") == null) {
            System.setProperty("java.rmi.server.hostname", "localhost");
        }
        this.objeto = new AdminRemoto(estado);
        IAdminServico stub = (IAdminServico) UnicastRemoteObject.exportObject(objeto, 0);

        this.registo = LocateRegistry.createRegistry(portoRmi);

        registo.rebind(IAdminServico.NOME, stub);
    }

    /** Retira o objeto e o registo, para o processo poder terminar. */
    @Override
    public void close() throws NoSuchObjectException {
        UnicastRemoteObject.unexportObject(objeto, true);
        UnicastRemoteObject.unexportObject(registo, true);
    }
}
