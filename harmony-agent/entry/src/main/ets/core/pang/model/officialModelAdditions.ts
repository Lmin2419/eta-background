// Additional presets from app/src/main/kotlin/io/github/mangi/eta/data/provider/OfficialModelCatalog.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import type { ModelMetadata } from '../../modelMetadata';
export const PANG_OFFICIAL_ADDITIONS:Record<string,ModelMetadata[]> = {
  "gemini": [
    {
      "catalogId": "builtin-gemini-helium",
      "id": "gemini-helium",
      "name": "Gemini Helium",
      "ownedBy": "google",
      "inputModalities": [
        "text",
        "image"
      ],
      "toolCall": true,
      "reasoning": true,
      "structuredOutput": true,
      "catalogContextWindow": 1048576,
      "source": "catalog",
      "outputModalities": [
        "text"
      ],
      "contextWindow": 1048576
    },
    {
      "catalogId": "builtin-gemini-4-neon",
      "id": "gemini-4-neon",
      "name": "Gemini 4 Neon",
      "ownedBy": "google",
      "inputModalities": [
        "text",
        "image"
      ],
      "toolCall": true,
      "reasoning": true,
      "structuredOutput": true,
      "catalogContextWindow": 1048576,
      "source": "catalog",
      "outputModalities": [
        "text"
      ],
      "contextWindow": 1048576
    },
    {
      "catalogId": "builtin-gemini-4-hydrogen",
      "id": "gemini-4-hydrogen",
      "name": "Gemini 4 Hydrogen",
      "ownedBy": "google",
      "inputModalities": [
        "text",
        "image"
      ],
      "toolCall": true,
      "reasoning": true,
      "structuredOutput": true,
      "catalogContextWindow": 1048576,
      "source": "catalog",
      "outputModalities": [
        "text"
      ],
      "contextWindow": 1048576
    },
    {
      "catalogId": "builtin-gemini-4-carbon",
      "id": "gemini-4-carbon",
      "name": "Gemini 4 Carbon",
      "ownedBy": "google",
      "inputModalities": [
        "text",
        "image"
      ],
      "toolCall": true,
      "reasoning": true,
      "catalogContextWindow": 1048576,
      "source": "catalog",
      "outputModalities": [
        "text"
      ],
      "contextWindow": 1048576
    }
  ],
  "volcengine": [
    {
      "catalogId": "builtin-volcengine-doubao-seed-evolving",
      "id": "doubao-seed-evolving",
      "name": "Doubao Seed Evolving",
      "ownedBy": "volcengine",
      "inputModalities": [
        "text",
        "image",
        "video"
      ],
      "toolCall": true,
      "reasoning": true,
      "structuredOutput": true,
      "catalogContextWindow": 1000000,
      "source": "catalog",
      "outputModalities": [
        "text"
      ]
    },
    {
      "catalogId": "builtin-volcengine-doubao-seed-2-1-pro",
      "id": "doubao-seed-2-1-pro-260915",
      "name": "Doubao Seed 2.1 Pro",
      "ownedBy": "volcengine",
      "inputModalities": [
        "text",
        "image",
        "video"
      ],
      "toolCall": true,
      "reasoning": true,
      "structuredOutput": true,
      "catalogContextWindow": 1000000,
      "source": "catalog",
      "outputModalities": [
        "text"
      ]
    },
    {
      "catalogId": "builtin-volcengine-doubao-seed-2-1-turbo",
      "id": "doubao-seed-2-1-turbo-260628",
      "name": "Doubao Seed 2.1 Turbo",
      "ownedBy": "volcengine",
      "inputModalities": [
        "text",
        "image",
        "video"
      ],
      "toolCall": true,
      "reasoning": true,
      "structuredOutput": true,
      "catalogContextWindow": 256000,
      "source": "catalog",
      "outputModalities": [
        "text"
      ]
    },
    {
      "catalogId": "builtin-volcengine-doubao-seed-2-1-lite",
      "id": "doubao-seed-2-1-lite-260915",
      "name": "Doubao Seed 2.1 Lite",
      "ownedBy": "volcengine",
      "inputModalities": [
        "text",
        "image",
        "video"
      ],
      "toolCall": true,
      "reasoning": true,
      "structuredOutput": true,
      "catalogContextWindow": 1000000,
      "source": "catalog",
      "outputModalities": [
        "text"
      ]
    }
  ],
  "zhipu": [
    {
      "catalogId": "builtin-zhipu-glm-5-4",
      "id": "glm-5.4",
      "name": "GLM-5.4",
      "ownedBy": "zhipu",
      "inputModalities": [
        "text",
        "image",
        "video"
      ],
      "toolCall": true,
      "reasoning": true,
      "structuredOutput": true,
      "catalogContextWindow": 1000000,
      "source": "catalog",
      "outputModalities": [
        "text"
      ]
    },
    {
      "catalogId": "builtin-zhipu-glm-5-3",
      "id": "glm-5.3",
      "name": "GLM-5.3",
      "ownedBy": "zhipu",
      "inputModalities": [
        "text"
      ],
      "toolCall": true,
      "reasoning": true,
      "structuredOutput": true,
      "catalogContextWindow": 1000000,
      "source": "catalog",
      "outputModalities": [
        "text"
      ]
    },
    {
      "catalogId": "builtin-zhipu-glm-5-3-flash",
      "id": "glm-5.3-flash",
      "name": "GLM-5.3 Flash",
      "ownedBy": "zhipu",
      "inputModalities": [
        "text",
        "image",
        "video"
      ],
      "toolCall": true,
      "reasoning": true,
      "structuredOutput": true,
      "catalogContextWindow": 1000000,
      "source": "catalog",
      "outputModalities": [
        "text"
      ]
    },
    {
      "catalogId": "builtin-zhipu-glm-5-3-flashx",
      "id": "glm-5.3-flashx",
      "name": "GLM-5.3 FlashX",
      "ownedBy": "zhipu",
      "inputModalities": [
        "text",
        "image",
        "video"
      ],
      "toolCall": true,
      "reasoning": true,
      "structuredOutput": true,
      "catalogContextWindow": 1000000,
      "source": "catalog",
      "outputModalities": [
        "text"
      ]
    }
  ],
  "hunyuan": [
    {
      "catalogId": "builtin-hunyuan-hy4",
      "id": "hy4",
      "name": "Hunyuan 4",
      "ownedBy": "tencent",
      "inputModalities": [
        "text",
        "image"
      ],
      "toolCall": true,
      "reasoning": true,
      "structuredOutput": true,
      "catalogContextWindow": 1000000,
      "source": "catalog",
      "outputModalities": [
        "text"
      ]
    },
    {
      "catalogId": "builtin-hunyuan-hy4-flash",
      "id": "hy4-flash",
      "name": "Hunyuan 4 Flash",
      "ownedBy": "tencent",
      "inputModalities": [
        "text",
        "image"
      ],
      "toolCall": true,
      "reasoning": true,
      "structuredOutput": true,
      "catalogContextWindow": 1000000,
      "source": "catalog",
      "outputModalities": [
        "text"
      ]
    }
  ]
};
