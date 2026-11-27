package tp.sd2627.admin;

import java.rmi.Remote;
import java.rmi.RemoteException;
import java.util.List;

import tp.sd2627.protocolo.ErroPedido;

/**
 * A interface remota da consola de administração. Extensão nossa, listada no relatório.
 *
 * Fica registada no registo RMI do servidor com o nome {@link #NOME}.
 * Todas as operações podem lançar RemoteException: a rede ou o servidor podem falhar a
 * meio de uma chamada, e o RMI não esconde essa falha.
 */
public interface IAdminServico extends Remote {

    String NOME = "admin";

    /** Os leilões, uma linha "LEILAO <registo>" cada, por id crescente (como o LISTAR). */
    List<String> listarLeiloes() throws RemoteException;

    /** Os utilizadores com sessão iniciada em pelo menos uma ligação TCP. */
    List<String> listarSessoes() throws RemoteException;

    /**
     * Cancela um leilão aberto: fecha-o sem vencedor, grava e anuncia.
     * ErroPedido com código INEXISTENTE ou FECHADO se não for possível, INTERNO se a
     * gravação falhar. Quando regressa sem exceção, o cancelamento já está gravado.
     */
    void cancelar(int id) throws RemoteException, ErroPedido;
}
