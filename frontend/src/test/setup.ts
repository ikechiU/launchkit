import '@testing-library/jest-dom/vitest'
import { configure } from '@testing-library/react'

// Routes load lazily, so findBy* may wait for a chunk to import. The 1 s default is too tight on
// slower CI runners; 5 s still fails fast when something is really missing.
configure({ asyncUtilTimeout: 5000 })
