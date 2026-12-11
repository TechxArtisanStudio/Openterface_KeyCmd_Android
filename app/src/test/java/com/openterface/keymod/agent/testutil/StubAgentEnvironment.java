package com.openterface.keymod.agent.testutil;

import com.openterface.keymod.BluetoothService;
import com.openterface.keymod.ConnectionManager;
import com.openterface.keymod.agent.core.AgentEnvironment;
import com.openterface.terminal.CredentialProfile;
import com.openterface.terminal.SshClient;

/**
 * Stub implementation of AgentEnvironment for testing.
 * <p>
 * All methods return null or are no-ops by default.
 * Use builder methods to configure specific behavior.
 * </p>
 */
public class StubAgentEnvironment implements AgentEnvironment {

    private CredentialProfile activeSshProfile;
    private SshClient sshClient;
    private BluetoothService bluetoothService;
    private ConnectionManager connectionManager;

    @Override
    public CredentialProfile getActiveSshProfile() {
        return activeSshProfile;
    }

    @Override
    public void setActiveSshProfile(CredentialProfile profile) {
        this.activeSshProfile = profile;
    }

    @Override
    public SshClient getSshClient() {
        return sshClient;
    }

    @Override
    public void setSshClient(SshClient client) {
        this.sshClient = client;
    }

    @Override
    public BluetoothService getBluetoothService() {
        return bluetoothService;
    }

    @Override
    public ConnectionManager getConnectionManager() {
        return connectionManager;
    }

    // Builder methods for test configuration

    public StubAgentEnvironment withSshProfile(CredentialProfile profile) {
        this.activeSshProfile = profile;
        return this;
    }

    public StubAgentEnvironment withSshClient(SshClient client) {
        this.sshClient = client;
        return this;
    }

    public StubAgentEnvironment withBluetoothService(BluetoothService service) {
        this.bluetoothService = service;
        return this;
    }

    public StubAgentEnvironment withConnectionManager(ConnectionManager manager) {
        this.connectionManager = manager;
        return this;
    }
}
