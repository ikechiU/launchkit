import { clsx, type ClassValue } from 'clsx'
import { twMerge } from 'tailwind-merge'

/**
 * Joins class names, the last of two conflicting ones winning. Components on the landing page use plain
 * clsx instead, which keeps tailwind-merge out of its JavaScript budget: don't pass those conflicting classes.
 */
export function cn(...inputs: ClassValue[]) {
  return twMerge(clsx(inputs))
}
