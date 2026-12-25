export interface SyncVersions {
  routinesVersion: number;
  exercisesVersion: number;
  usersVersion: number;
  bodyProgressVersion: number;
  remindersVersion: number;
  nutritionVersion: number;
  lastUpdated: number;
}

class SyncManager {
  private routinesVersion: number = Date.now();
  private exercisesVersion: number = Date.now();
  private usersVersion: number = Date.now();
  private bodyProgressVersion: number = Date.now();
  private remindersVersion: number = Date.now();
  private nutritionVersion: number = Date.now();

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

  bumpReminders(): number {
    this.remindersVersion = Date.now();
    return this.remindersVersion;
  }

  bumpNutrition(): number {
    this.nutritionVersion = Date.now();
    return this.nutritionVersion;
  }

  getVersions(): SyncVersions {
    return {
      routinesVersion: this.routinesVersion,
      exercisesVersion: this.exercisesVersion,
      usersVersion: this.usersVersion,
      bodyProgressVersion: this.bodyProgressVersion,
      remindersVersion: this.remindersVersion,
      nutritionVersion: this.nutritionVersion,
      lastUpdated: Math.max(
        this.routinesVersion,
        this.exercisesVersion,
        this.usersVersion,
        this.bodyProgressVersion,
        this.remindersVersion,
        this.nutritionVersion
      ),
    };
  }
}

export const syncManager = new SyncManager();
