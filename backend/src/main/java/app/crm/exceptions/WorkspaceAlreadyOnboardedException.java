package app.crm.exceptions;

public class WorkspaceAlreadyOnboardedException extends RuntimeException {
    public WorkspaceAlreadyOnboardedException() {
        super("Workspace already configured");
    }
}
