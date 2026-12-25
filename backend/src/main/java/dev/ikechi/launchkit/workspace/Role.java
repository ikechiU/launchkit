package dev.ikechi.launchkit.workspace;

/** What someone may do in one workspace, least first. Each role can do everything the ones before it can. */
public enum Role {

	/** Sees the workspace and works on its projects. */
	MEMBER,

	/** Also renames the workspace and manages everyone but its owners. */
	ADMIN,

	/** Also manages owners and deletes the workspace. There is always at least one. */
	OWNER;

	public boolean atLeast(Role other) {
		return compareTo(other) >= 0;
	}

}
