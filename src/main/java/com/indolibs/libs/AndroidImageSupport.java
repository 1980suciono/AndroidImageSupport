package com.indolibs.libs;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import java.io.File;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import android.util.LruCache;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;

public class AndroidImageSupport extends CacheManager2{
	private final LruCache<String, Bitmap> memoryCache;
	
	//context.getExternalCacheDir() or context.getCacheDir() or other
	public AndroidImageSupport(File cacheDir) {
		this(cacheDir, calculateDefaultCacheSizeKb());  
    }
	
	public AndroidImageSupport(File cacheDir, int maxMemoryCacheSizeKb) {
        super(cacheDir);
        int cacheSize = Math.max(1024, maxMemoryCacheSizeKb); // minimal 1 MB
        this.memoryCache = new LruCache<String, Bitmap>(cacheSize) {
            @Override
            protected int sizeOf(String key, Bitmap value) {
                if (value == null || value.isRecycled()) {
                    return 0;
                }
                return Math.max(1, value.getByteCount() / 1024);
            }

            @Override
            protected void entryRemoved(boolean evicted, String key, Bitmap oldValue, Bitmap newValue) {
                // Tidak memanggil recycle() di sini karena bitmap mungkin masih direferensikan UI/ImageView
            }
        };
    }

    private static int calculateDefaultCacheSizeKb() {
        long maxMemoryBytes = Runtime.getRuntime().maxMemory();
        int maxKb = (int) (maxMemoryBytes / 1024L / 8L);
        return Math.max(2048, maxKb); // minimal 2 MB
    }

    private String buildScaleKey(String key, int downScale) {
        int effectiveScale = Math.max(1, downScale);
        return "scale:" + key + "#" + effectiveScale;
    }

    private String buildCropKey(String key, int reqWidth, int reqHeight) {
        int w = Math.max(1, reqWidth);
        int h = Math.max(1, reqHeight);
        return "crop:" + key + "#" + w + "x" + h;
    }

    public Bitmap getFromMemoryCache(String key) {
        if (key == null) {
            return null;
        }
        Bitmap cached = memoryCache.get(key);
        if (cached != null && !cached.isRecycled()) {
            return cached;
        }
        if (cached != null && cached.isRecycled()) {
            memoryCache.remove(key);
        }
        return null;
    }

    public void putToMemoryCache(String key, Bitmap bitmap) {
        if (key == null || bitmap == null || bitmap.isRecycled()) {
            return;
        }
        memoryCache.put(key, bitmap);
    }

    public void removeFromMemoryCache(String key) {
        if (key != null) {
            memoryCache.remove(key);
        }
    }

    public void clearMemoryCache() {
        memoryCache.evictAll();
    }
    
	private int calculateSampleSizeByScale(int downScale) {
        if (downScale <= 1) {
            return 1;
        }
        int sampleSize = 1;
        while ((sampleSize * 2) <= downScale) {
            sampleSize *= 2;
        }
        return sampleSize;
    }
	
	private int calculateSampleSizeByDimensions(int srcWidth, int srcHeight, int reqWidth, int reqHeight) {
        int sampleSize = 1;
        if (srcHeight > reqHeight || srcWidth > reqWidth) {
            final int halfHeight = srcHeight / 2;
            final int halfWidth = srcWidth / 2;
            while ((halfHeight / sampleSize) >= reqHeight && (halfWidth / sampleSize) >= reqWidth) {
                sampleSize *= 2;
            }
        }
        return sampleSize;
    }

	public Bitmap retrieveBitmap(String str, int downScale) {
        if (str == null) {
            return null;
        }

        String cacheKey = buildScaleKey(str, downScale);
        Bitmap cached = getFromMemoryCache(cacheKey);
        if (cached != null) {
            return cached;
        }

        byte[] data = retrieveData(str);
        if (data == null || data.length == 0) {
            return null;
        }

        Bitmap decoded = bytesToBitmap(data, downScale);
        if (decoded != null) {
            putToMemoryCache(cacheKey, decoded);
        }
        return decoded;
    }
	
	public Bitmap retrieveCenterCrop(String str, int reqWidth, int reqHeight) {
        if (str == null) {
            return null;
        }

        String cacheKey = buildCropKey(str, reqWidth, reqHeight);
        Bitmap cached = getFromMemoryCache(cacheKey);
        if (cached != null) {
            return cached;
        }

        byte[] data = retrieveData(str);
        if (data == null || data.length == 0) {
            return null;
        }

        Bitmap cropped = resizeCenterCrop(data, reqWidth, reqHeight);
        if (cropped != null) {
            putToMemoryCache(cacheKey, cropped);
        }
        return cropped;
    }
	
	public Bitmap retrieveBitmap(String str) {
        return retrieveBitmap(str, 1);
    }
	
    public byte[] bitmapToBytes(Bitmap bitmap) {
		if (bitmap == null||bitmap.isRecycled())return null;
        try(ByteArrayOutputStream byteArrayOutputStream = new ByteArrayOutputStream()){
			bitmap.compress(Bitmap.CompressFormat.PNG, 100, byteArrayOutputStream);
			return byteArrayOutputStream.toByteArray();
		}catch (IOException e) {
            return null;
        }
    }
	
	public Bitmap resizeImage(byte[] imageBytes, int reqWidth, int reqHeight){
		if (imageBytes == null || imageBytes.length == 0) {
			return null;
		}
		
		if (reqWidth <= 0 || reqHeight <= 0) {
			throw new IllegalArgumentException("reqWidth and reqHeight must be greater than 0");
		}
	
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.length, options);

        int srcWidth = options.outWidth;
        int srcHeight = options.outHeight;
		
		if (srcWidth <= 0 || srcHeight <= 0) {
            return null;
        }

		options.inSampleSize = calculateSampleSizeByDimensions(srcWidth,srcHeight,reqWidth,reqHeight);
        options.inJustDecodeBounds = false;
		options.inPreferredConfig = Bitmap.Config.RGB_565;//hemat 50% RAM dibanding ARGB_8888 (tanpa alpha)
        Bitmap decodedBitmap = BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.length, options);

        if (decodedBitmap == null) return null;
		
		if (decodedBitmap.getWidth() != reqWidth || decodedBitmap.getHeight() != reqHeight) {
            Bitmap scaledBitmap = Bitmap.createScaledBitmap(decodedBitmap, reqWidth, reqHeight, true);
            if (scaledBitmap != decodedBitmap) {
                decodedBitmap.recycle();
            }
            return scaledBitmap;
        }

        return decodedBitmap;
    }
	
	public Bitmap resizeImage(Bitmap originalImage, int reqWidth, int reqHeight) {
        if (originalImage == null || originalImage.isRecycled()) {
            return null;
        }

        reqWidth = Math.max(1, reqWidth);
        reqHeight = Math.max(1, reqHeight);

        if (originalImage.getWidth() == reqWidth && originalImage.getHeight() == reqHeight) {
            return originalImage;
        }

        Bitmap.Config config = originalImage.getConfig() != null
                ? originalImage.getConfig()
                : Bitmap.Config.RGB_565;

        Bitmap resizedImage = Bitmap.createBitmap(reqWidth, reqHeight, config);
        Canvas canvas = new Canvas(resizedImage);

        Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
        Rect srcRect = new Rect(0, 0, originalImage.getWidth(), originalImage.getHeight());
        Rect dstRect = new Rect(0, 0, reqWidth, reqHeight);

        canvas.drawBitmap(originalImage, srcRect, dstRect, paint);
        return resizedImage;
    }
	
	public Bitmap resizeCenterCrop(byte[] imageBytes, int reqWidth, int reqHeight) {
        if (imageBytes == null || imageBytes.length == 0) {
            return null;
        }

        reqWidth = Math.max(1, reqWidth);
        reqHeight = Math.max(1, reqHeight);

        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.length, options);

        int srcWidth = options.outWidth;
        int srcHeight = options.outHeight;
        if (srcWidth <= 0 || srcHeight <= 0) {
            return null;
        }

        options.inSampleSize = calculateSampleSizeByDimensions(srcWidth, srcHeight, reqWidth, reqHeight);
        options.inJustDecodeBounds = false;
        options.inPreferredConfig = Bitmap.Config.RGB_565;

        Bitmap sampled = BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.length, options);
        if (sampled == null) {
            return null;
        }

        Bitmap cropped = resizeCenterCrop(sampled, reqWidth, reqHeight);
        if (cropped != sampled) {
            sampled.recycle();
        }
        return cropped;
    }

    public Bitmap resizeCenterCrop(Bitmap source, int reqWidth, int reqHeight) {
        if (source == null || source.isRecycled()) {
            return null;
        }

        reqWidth = Math.max(1, reqWidth);
        reqHeight = Math.max(1, reqHeight);

        int srcWidth = source.getWidth();
        int srcHeight = source.getHeight();

        if (srcWidth == reqWidth && srcHeight == reqHeight) {
            return source;
        }

        float scale = Math.max((float) reqWidth / srcWidth, (float) reqHeight / srcHeight);

        int scaledSrcWidth = Math.min(srcWidth, Math.max(1, Math.round(reqWidth / scale)));
        int scaledSrcHeight = Math.min(srcHeight, Math.max(1, Math.round(reqHeight / scale)));

        int left = (srcWidth - scaledSrcWidth) / 2;
        int top = (srcHeight - scaledSrcHeight) / 2;

        Rect srcRect = new Rect(left, top, left + scaledSrcWidth, top + scaledSrcHeight);
        Rect dstRect = new Rect(0, 0, reqWidth, reqHeight);

        Bitmap.Config config = source.getConfig() != null ? source.getConfig() : Bitmap.Config.RGB_565;
        Bitmap output = Bitmap.createBitmap(reqWidth, reqHeight, config);
        Canvas canvas = new Canvas(output);

        Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
        canvas.drawBitmap(source, srcRect, dstRect, paint);

        return output;
    }
	
	public byte[] zoomCenter(byte[] imgBytes, float zoomFactor) {
		if (imgBytes == null || imgBytes.length == 0) {
			return imgBytes;
		}

		if (Float.isNaN(zoomFactor) || Float.isInfinite(zoomFactor) || zoomFactor <= 1.0f) {
			return imgBytes;
		}

		Bitmap src = null;
		Bitmap cropped = null;
		try {
			src = bytesToBitmap(imgBytes, 1);
			if (src == null || src.isRecycled() || src.getWidth() <= 0 || src.getHeight() <= 0) {
				return imgBytes;
			}

			int srcW = src.getWidth();
			int srcH = src.getHeight();

			int cropW = Math.max(1, Math.min(srcW, Math.round(srcW / zoomFactor)));
			int cropH = Math.max(1, Math.min(srcH, Math.round(srcH / zoomFactor)));
			int left = Math.max(0, (srcW - cropW) / 2);
			int top = Math.max(0, (srcH - cropH) / 2);

			if (left + cropW > srcW) {
				cropW = Math.max(1, srcW - left);
			}
			if (top + cropH > srcH) {
				cropH = Math.max(1, srcH - top);
			}

			cropped = Bitmap.createBitmap(src, left, top, cropW, cropH);
			if (cropped == null || cropped.isRecycled()) {
				return imgBytes;
			}

			byte[] resultBytes = bitmapToBytes(cropped);
			return (resultBytes != null && resultBytes.length > 0) ? resultBytes : imgBytes;
		} catch (OutOfMemoryError | IllegalArgumentException e) {
			return imgBytes;
		} finally {
			if (cropped != null && cropped != src && !cropped.isRecycled()) {
				cropped.recycle();
			}
			if (src != null && !src.isRecycled()) {
				src.recycle();
			}
		}
	}

	
	public Bitmap bytesToBitmap(byte[] imageBytes, int downScale){
		if (imageBytes == null || imageBytes.length == 0) {
            return null;
        }
       
		BitmapFactory.Options options = new BitmapFactory.Options();
		options.inJustDecodeBounds = true; // Set true dulu untuk membaca dimensi asli tanpa memuat pixel ke memori
		BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.length, options);

		int srcWidth = options.outWidth;
		int srcHeight = options.outHeight;
		if (srcWidth <= 0 || srcHeight <= 0) {
			return null;
		}

		int effectiveScale = Math.max(1, downScale);
		options.inSampleSize = (effectiveScale > 1) ? calculateSampleSizeByScale(effectiveScale) : 1;
		options.inJustDecodeBounds = false; // Set false kembali agar proses decode sebenarnya berjalan dengan ukuran terkompresi
		options.inPreferredConfig = Bitmap.Config.RGB_565;//hemat 50% RAM
		Bitmap decodedBitmap = BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.length, options);
		if (decodedBitmap == null) {
			return null;
		}

		if (effectiveScale > 1) {
			int targetWidth = Math.max(1, srcWidth / effectiveScale);
			int targetHeight = Math.max(1, srcHeight / effectiveScale);

			if (decodedBitmap.getWidth() != targetWidth || decodedBitmap.getHeight() != targetHeight) {
				Bitmap scaledBitmap = Bitmap.createScaledBitmap(decodedBitmap, targetWidth, targetHeight, true);
				if (scaledBitmap != decodedBitmap) {
					decodedBitmap.recycle();
				}
				return scaledBitmap;
			}
		}

		return decodedBitmap;
        
    }
}