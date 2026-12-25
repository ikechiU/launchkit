package dev.ikechi.launchkit.plan;

/** What a workspace pays for. To change a limit, change it here. */
public enum Plan {

	FREE("Free", 0, 5, 3), PRO("Pro", 19, 10, 50), BUSINESS("Business", 49, 50, null);

	private final String label;

	private final int dollarsAMonth;

	private final Integer people;

	private final Integer projects;

	Plan(String label, int dollarsAMonth, Integer people, Integer projects) {
		this.label = label;
		this.dollarsAMonth = dollarsAMonth;
		this.people = people;
		this.projects = projects;
	}

	public String label() {
		return label;
	}

	public int dollarsAMonth() {
		return dollarsAMonth;
	}

	/** The most members, counting unanswered invites, or null for no limit. */
	public Integer people() {
		return people;
	}

	/** The most projects, or null for no limit. */
	public Integer projects() {
		return projects;
	}

}
