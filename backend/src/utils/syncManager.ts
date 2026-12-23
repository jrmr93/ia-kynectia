export interface SyncVersions {
  routinesVersion: number;
  exercisesVersion: number;
  usersVersion: number;
  bodyProgressVersion: number;
  lastUpdated: number;
}

class SyncManager {
  private routinesVersion: number = Date.now();
  private exercisesVersion: number = Date.now();
  private usersVersion: number = Date.now();
  private bodyProgressVersion: number = Date.now();

  bumpRoutines(): number {
    this.routinesVersion = Date.now();
    return this.routinesVersion;
  }

  bumpExercises(): number {
    this.exercisesVersion = Date.now();
    return this.exercisesVersion;
  }

  bumpUsers(): number {
    this.usersVersion = Date.now();
    return this.usersVersion;
  }

  bumpBodyProgress(): number {
    this.bodyProgressVersion = Date.now();
    return this.bodyProgressVersion;
  }

  getVersions(): SyncVersions {
    return {
      routinesVersion: this.routinesVersion,
      exercisesVersion: this.exercisesVersion,
      usersVersion: this.usersVersion,
      bodyProgressVersion: this.bodyProgressVersion,
      lastUpdated: Math.max(
        this.routinesVersion,
        this.exercisesVersion,
        this.usersVersion,
        this.bodyProgressVersion
      ),
    };
  }
}

export const syncManager = new SyncManager();
