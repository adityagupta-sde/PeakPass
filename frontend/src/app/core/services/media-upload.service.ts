import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, throwError } from 'rxjs';
import { environment } from '../../../environments/environment';

export interface UploadedImageResponse {
  id: string;
  url: string;
  contentType: string;
  size: number;
}

const MAX_IMAGE_BYTES = 5 * 1024 * 1024;
const ALLOWED_MIME_TYPES = new Set(['image/jpeg', 'image/jpg', 'image/png', 'image/webp', 'image/gif']);

@Injectable({ providedIn: 'root' })
export class MediaUploadService {
  private readonly http = inject(HttpClient);
  private readonly uploadUrl = `${environment.apiBaseUrl}/uploads/images`;

  uploadImage(file: File): Observable<UploadedImageResponse> {
    if (!file) {
      return throwError(() => new Error('Please choose an image from your device or gallery.'));
    }
    if (!ALLOWED_MIME_TYPES.has((file.type || '').toLowerCase()) && !file.type.startsWith('image/')) {
      return throwError(() => new Error('Unsupported file type. Please choose a JPG, PNG, WebP, or GIF image.'));
    }
    if (file.size > MAX_IMAGE_BYTES) {
      return throwError(() => new Error('Image is too large. Please choose an image of 5 MB or smaller.'));
    }

    const formData = new FormData();
    formData.append('file', file);
    return this.http.post<UploadedImageResponse>(this.uploadUrl, formData);
  }
}
