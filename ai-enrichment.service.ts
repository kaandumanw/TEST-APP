import { GoogleGenAI, Type } from "@google/generative-ai";
import { PrismaClient } from "@prisma/client";

const prisma = new PrismaClient();
const ai = new GoogleGenAI({ apiKey: process.env.GEMINI_API_KEY });

export interface RawCard {
  hanzi: string;
  pinyin: string;
  meaning: string;
}

/**
 * STEP A: AI LINGUISTIC ENRICHMENT (Gemini API with retry mechanics)
 */
async function callGeminiEnrichmentWithRetry(rawCards: RawCard[], maxAttempts = 3): Promise<any[]> {
  const model = "gemini-3.5-flash"; 
  const prompt = `Enrich these Chinese elements for our metrics platform: ${JSON.stringify(rawCards)}`;

  // Strict structured JSON format configuration matching spec
  const responseSchema = {
    type: Type.ARRAY,
    items: {
      type: Type.OBJECT,
      properties: {
        hanzi: { type: Type.STRING },
        hsk_level: { type: Type.INTEGER, description: "The official HSK level (1-9) for this character/word." },
        radical_breakdown: { type: Type.STRING, description: "e.g., 女 (Woman) + 子 (Child)" },
        mnemonic_hint: { type: Type.STRING, description: "A clever logical memory hint." },
        example_sentence: { type: Type.STRING, description: "Strictly follow STPVO syntax (Subject-Time-Place-Verb-Object)." },
        example_pinyin: { type: Type.STRING },
        example_translation: { type: Type.STRING }
      },
      required: ["hanzi", "hsk_level", "radical_breakdown", "mnemonic_hint", "example_sentence", "example_pinyin", "example_translation"]
    }
  };

  let attempt = 1;
  let delayMs = 1000;

  while (attempt <= maxAttempts) {
    try {
      const response = await ai.models.generateContent({
        model: model,
        contents: prompt,
        config: {
          responseMimeType: "application/json",
          responseSchema: responseSchema,
          temperature: 0.1
        }
      });

      const responseText = response.text;
      if (!responseText) {
        throw new Error("Empty representation returned from model");
      }
      return JSON.parse(responseText);
    } catch (error) {
      console.warn(`Enrichment attempt ${attempt} failed:`, error);
      if (attempt === maxAttempts) {
        throw new Error(`Enrichment failed after ${maxAttempts} attempts`);
      }
      await new Promise(resolve => setTimeout(resolve, delayMs));
      delayMs *= 2; // Exponential backoff scaling
      attempt++;
    }
  }
  return [];
}

/**
 * THE DUAL-STEP ENRICHMENT PIPELINE (CRITICAL SERVICE LOGIC)
 */
export async function enrichHanziData(rawCards: RawCard[], deckId: string) {
  // STEP A: AI LINGUISTIC ENRICHMENT
  const aiLinguisticOutputs = await callGeminiEnrichmentWithRetry(rawCards);

  const finalCards = [];

  // STEP B: MULTI-CHAR VECTOR DATA INJECTION (Database Lookup & Aggregation)
  for (const enriched of aiLinguisticOutputs) {
    const wordString = enriched.hanzi;
    let accumulatedStrokeCount = 0;
    const aggregatedStrokes: any[] = [];

    // Separate multi-character string into individual single characters
    const individualChars = Array.from(wordString);

    for (const charStr of individualChars) {
      // Fast Prisma transactional database lookup
      const dictRecord = await prisma.staticHanziDict.findUnique({
        where: { hanzi: charStr }
      });

      if (dictRecord) {
        accumulatedStrokeCount += dictRecord.stroke_count;
        aggregatedStrokes.push(dictRecord.stroke_data);
      } else {
        // Fallback default parameters for unseen glyph structural components
        accumulatedStrokeCount += 5;
        aggregatedStrokes.push({ info: `mock vector stroke for ${charStr}` });
      }
    }

    // Save final highly-dense Flashcard record to Postgres database via Prisma
    const savedCard = await prisma.flashcard.create({
      data: {
        deck_id: deckId,
        hanzi: enriched.hanzi,
        pinyin: rawCards.find(c => c.hanzi === enriched.hanzi)?.pinyin || enriched.example_pinyin,
        meaning: rawCards.find(c => c.hanzi === enriched.hanzi)?.meaning || enriched.example_translation,
        radical_breakdown: enriched.radical_breakdown,
        mnemonic_hint: enriched.mnemonic_hint,
        stroke_svgs: aggregatedStrokes,
        stroke_count: accumulatedStrokeCount,
        hsk_level: enriched.hsk_level,
        example_sentence: enriched.example_sentence,
        example_pinyin: enriched.example_pinyin,
        example_translation: enriched.example_translation
      }
    });

    finalCards.push(savedCard);
  }

  return finalCards;
}
